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

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.awt.GridLayout;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;

import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXLabel;
import laevatain.component.ARXPopup;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import tuatha.de.danaan.mpv.Mpv;

/**
 * The transport strip under a video: a seek bar with chapter marks, the playback buttons, volume,
 * subtitles and speed.
 * <p>
 * The component only draws state and reports gestures through {@link Actions}; the player stays
 * with {@link VideoViewer}. It is an ordinary lightweight panel, so it can sit directly on top of
 * the video surface.
 * </p>
 */
final class VideoControls extends JPanel {

    /** Callbacks for the gestures the strip cannot perform by itself. */
    interface Actions {

        void togglePlayback();

        void moveSection(int delta);

        void jump(double seconds);

        void jumpChapter(int delta);

        /** Called while the seek bar moves; the fraction is between 0 and 1. */
        void seekPreview(double fraction);

        /** Called when the seek bar is released; the fraction is between 0 and 1. */
        void seekCommit(double fraction);

        /** Requests a still frame of the video at a whole second for the hover preview. */
        void seekPreviewImage(long seconds);

        /** Keeps the overlay on screen while the pointer is over the seek bar. */
        void controlsHover(boolean hovering);

        void volumeChanged(int level);

        void toggleMute();

        void toggleSubtitle();

        /** Moves playback to the next display. */
        void switchDisplay();

        void speedChanged(double value);

        void loopChanged(boolean enabled);
    }

    private static final Icon PLAY = Icons.of("material-symbols-light:play-arrow-rounded", 22, Color.WHITE);

    private static final Icon PAUSE = Icons.of("material-symbols-light:pause-rounded", 22, Color.WHITE);

    private static final Color SPEED_ACTIVE = new Color(0x3EA6FF);

    private static final Color SPEED_MENU_BACKGROUND = new Color(0x1B1D22);

    private static final Color SPEED_MENU_HOVER = new Color(0x303743);

    private static final Color SPEED_MENU_SELECTED = new Color(0x29486D);

    private static final Color SPEED_MENU_TEXT = new Color(0xEDF1F7);

    private final Actions actions;

    private final Slider seek;

    private final Slider volume;

    private final JButton play = control(PLAY, "再生");

    private final JButton prevSection = control(Icons.of("material-symbols-light:arrow-left-alt-rounded", 22, Color.WHITE), "前の項目");

    private final JButton nextSection = control(Icons.of("material-symbols-light:arrow-right-alt-rounded", 22, Color.WHITE), "次の項目");

    private final JButton rewind10 = control(Icons.of("andrsrxn:seek-backward-ten", 22, Color.WHITE), "10秒戻る");

    private final JButton forward10 = control(Icons.of("andrsrxn:seek-forward-ten", 22, Color.WHITE), "10秒進む");

    private final JButton prevChapter = control(Icons
            .of("material-symbols-light:skip-previous-outline-rounded", 34, Color.WHITE), "前のチャプター");

    private final JButton nextChapter = control(Icons.of("material-symbols-light:skip-next-outline-rounded", 34, Color.WHITE), "次のチャプター");

    private final JButton mute = control(speaker(false), "ミュート");

    private final JButton subtitle = control(subtitleIcon(false), "字幕の表示");

    private final JButton display = control(Icons.of("mdi:monitor", 20, Color.WHITE), "ディスプレイを切り替え");

    private final JButton speed = control(speedIcon(1), "再生速度");

    private final JToggleButton loop = loopControl();

    /** Created with the popup on first use; null until the speed menu is actually opened. */
    private JPanel speedPanel;

    private final ARXPopup speedPopup;

    private final JLabel videoTitle = new ARXLabel();

    private final JLabel time = new ARXLabel("00:00 / 00:00");

    private double duration;

    private int previewInterval = VideoViewer.previewInterval(0);

    /** Whole second currently shown in the seek preview, or -1 when the pointer is away. */
    private long previewSecond = -1;

    private boolean seekHovering;

    private boolean paused = true;

    private boolean muted;

    private boolean subtitleVisible;

    private double speedValue = 1;

    VideoControls(Actions actions) {
        super(new BorderLayout());
        this.actions = actions;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
        setPreferredSize(new Dimension(0, 208));

        seek = new Slider(this::previewSeek, this::commitSeek, fraction -> clock(duration * fraction), this::hoverSeek);
        seek.setRange(0, 1000);
        seek.trackOffset(11);
        // Only the lower part reacts to the pointer; the rest is room for the YouTube-style
        // preview.
        seek.setPreferredSize(new Dimension(600, 170));
        volume = new Slider(this::applyVolume, () -> {
        }, null, null);
        volume.setRange(0, 100);
        volume.value(100);
        volume.setPreferredSize(new Dimension(110, 18));

        videoTitle.setForeground(Color.WHITE);
        videoTitle.setFont(Theme.font(Font.PLAIN, 12));
        videoTitle.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
        time.setForeground(Color.WHITE);
        time.setFont(Theme.font(Font.PLAIN, 13));
        time.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 0));
        time.setHorizontalAlignment(SwingConstants.LEFT);

        ARXFlexPanel rowLeft = new ARXFlexPanel().gap(6);
        rowLeft.setOpaque(false);
        rowLeft.add(subtitle);
        // Switching displays only makes sense when more than one is attached; the reference to the
        // viewer remembers the choice for the next playback.
        boolean multipleDisplays = !GraphicsEnvironment.isHeadless()
                && GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices().length > 1;
        display.setVisible(multipleDisplays);
        rowLeft.add(display);
        rowLeft.add(mute);
        rowLeft.add(volume);
        rowLeft.add(time);

        ARXFlexPanel rowCentre = new ARXFlexPanel().gap(12);
        rowCentre.setOpaque(false);
        rowCentre.spacer();
        rowCentre.add(prevSection);
        rowCentre.add(prevChapter);
        rowCentre.add(rewind10);
        rowCentre.add(play);
        rowCentre.add(speed);
        rowCentre.add(loop);
        rowCentre.add(forward10);
        rowCentre.add(nextChapter);
        rowCentre.add(nextSection);
        rowCentre.spacer();

        ARXFlexPanel rowRight = new ARXFlexPanel().gap(8);
        rowRight.setOpaque(false);
        rowRight.spacer();
        rowRight.add(videoTitle, "wmin 0, wmax 100%, alignx right");

        ARXFlexPanel buttons = new ARXFlexPanel().gap(0).padding(0, 18, 6, 18);
        buttons.setOpaque(false);
        // Fixed columns keep the transport group centred no matter how long the file name is.
        buttons.add(rowLeft, "w 30%, wmin 0, wmax 30%, alignx left, aligny center");
        buttons.add(rowCentre, "w 40%, wmin 0, wmax 40%, aligny center");
        buttons.add(rowRight, "w 30%, wmin 0, wmax 30%, alignx right");

        add(seek, BorderLayout.NORTH);
        add(buttons, BorderLayout.SOUTH);

        play.addActionListener(event -> actions.togglePlayback());
        mute.addActionListener(event -> actions.toggleMute());
        subtitle.addActionListener(event -> actions.toggleSubtitle());
        display.addActionListener(event -> actions.switchDisplay());
        speedPopup = new ARXPopup(speed, () -> {
            JPanel panel = new JPanel(new GridLayout(0, 1, 0, 2));
            panel.setBackground(SPEED_MENU_BACKGROUND);
            for (int step = 1; step <= 8; step++) {
                panel.add(speedItem(step * 0.25));
            }
            speedPanel = panel;
            return panel;
        })
                .background(SPEED_MENU_BACKGROUND)
                .size(132, 266)
                .gap(10)
                .duration(140)
                .border(8, ARXPopup.Shadow.SMALL);
        speed.addActionListener(event -> speedPopup.show());
        loop.addActionListener(event -> actions.loopChanged(loop.isSelected()));
        prevSection.addActionListener(event -> actions.moveSection(-1));
        nextSection.addActionListener(event -> actions.moveSection(1));
        rewind10.addActionListener(event -> actions.jump(-10));
        forward10.addActionListener(event -> actions.jump(10));
        prevChapter.addActionListener(event -> actions.jumpChapter(-1));
        nextChapter.addActionListener(event -> actions.jumpChapter(1));
    }

    /**
     * Updates the clock, the seek knob and the play icon from the player.
     *
     * @param position the current position in seconds
     * @param duration the total length in seconds
     * @param paused whether playback is paused
     */
    void progress(double position, double duration, boolean paused) {
        // mpv reports no duration once a short clip has ended; keep the loaded length.
        if (duration > 0) {
            this.duration = duration;
        }
        if (!seek.dragging()) {
            String text = clock(position) + " / " + clock(duration);
            if (!text.equals(time.getText())) {
                time.setText(text);
            }
            seek.value(duration > 0 ? position / duration * 1000 : 0);
        }
        if (paused != this.paused) {
            this.paused = paused;
            play.setIcon(paused ? PLAY : PAUSE);
            play.setToolTipText(paused ? "再生" : "一時停止");
        }
    }

    /**
     * Places chapter starts on the seek bar.
     *
     * @param chapters the chapters of the loaded file
     * @param duration the total length in seconds
     */
    void chapters(List<Mpv.Chapter> chapters, double duration) {
        this.duration = duration;
        previewInterval = VideoViewer.previewInterval(duration);
        // Chapter jumps only make sense when the file actually reports chapters.
        boolean hasChapters = chapters != null && !chapters.isEmpty();
        prevChapter.setVisible(hasChapters);
        nextChapter.setVisible(hasChapters);
        if (duration <= 0) {
            seek.marks(List.of());
            return;
        }
        seek.marks(chapters.stream().map(chapter -> Math.max(0, Math.min(1, chapter.time() / duration))).toList());
    }

    void title(String title) {
        videoTitle.setText(title == null ? "" : title);
    }

    void volume(int level) {
        volume.value(level);
    }

    int volume() {
        return (int) Math.rint(volume.value());
    }

    void muted(boolean muted) {
        if (muted != this.muted) {
            this.muted = muted;
            mute.setIcon(speaker(muted));
            mute.setToolTipText(muted ? "ミュート解除" : "ミュート");
        }
    }

    void subtitleVisible(boolean visible) {
        if (visible != subtitleVisible) {
            subtitleVisible = visible;
            subtitle.setIcon(subtitleIcon(visible));
            subtitle.setToolTipText(visible ? "字幕を隠す" : "字幕を表示");
        }
    }

    void speed(double value) {
        if (value != speedValue) {
            speedValue = value;
            String label = speedLabel(value);
            speed.setIcon(speedIcon(value));
            speed.setToolTipText("再生速度 " + label + "x");
            if (speedPanel != null) {
                speedPanel.repaint();
            }
        }
    }

    void loop(boolean enabled) {
        if (loop.isSelected() != enabled) {
            loop.setSelected(enabled);
            loop.setIcon(loopIcon(enabled));
            loop.setToolTipText(enabled ? "ループ再生を解除" : "ループ再生");
            loop.repaint();
        }
    }

    /** Clears the strip when no video is loaded. */
    void reset() {
        duration = 0;
        time.setText("00:00 / 00:00");
        prevChapter.setVisible(false);
        nextChapter.setVisible(false);
        seek.marks(List.of());
        seek.value(0);
        previewSecond = -1;
        seekHovering = false;
        seek.preview(null);
        seek.previewPending(false);
        paused = true;
        play.setIcon(PLAY);
        play.setToolTipText("再生");
        loop(false);
    }

    /** Whether the user is holding the seek or volume knob. */
    boolean interacting() {
        return seek.dragging() || volume.dragging() || seekHovering;
    }

    /** The tall strip is transparent; only its real controls may claim pointer events. */
    @Override
    public boolean contains(int x, int y) {
        for (java.awt.Component child : getComponents()) {
            if (child.isVisible() && child.contains(x - child.getX(), y - child.getY())) {
                return true;
            }
        }
        return false;
    }

    private void previewSeek() {
        double target = duration * seek.value() / 1000;
        time.setText(clock(target) + " / " + clock(duration));
        actions.seekPreview(seek.value() / 1000);
    }

    private void commitSeek() {
        actions.seekCommit(seek.value() / 1000);
    }

    /** Requests the generated thumbnail for the interval under the pointer. */
    private void hoverSeek(double fraction) {
        if (fraction < 0) {
            seekHovering = false;
            previewSecond = -1;
            seek.preview(null);
            seek.previewPending(false);
            actions.controlsHover(false);
            return;
        }
        seekHovering = true;
        actions.controlsHover(true);
        long second = (long) (duration * fraction / previewInterval) * previewInterval;
        if (second != previewSecond) {
            previewSecond = second;
            seek.preview(null);
            seek.previewPending(true);
            actions.seekPreviewImage(second);
        }
    }

    /** Installs a fetched preview frame, provided the pointer has not moved on. */
    void previewImage(long second, BufferedImage image) {
        if (second == previewSecond) {
            seek.preview(image);
        }
    }

    /** Marks the hovered frame as waiting for the background thumbnail generation. */
    void previewPending(long second, boolean pending) {
        if (second == previewSecond) {
            seek.previewPending(pending);
        }
    }

    /** The generated set is complete, so stop waiting for a thumbnail that will not arrive. */
    void previewComplete() {
        seek.previewPending(false);
    }

    /** Drops a hover preview, e.g. when the chrome fades away. */
    void clearPreview() {
        previewSecond = -1;
        seekHovering = false;
        seek.preview(null);
        seek.previewPending(false);
    }

    private void applyVolume() {
        actions.volumeChanged(volume());
    }

    /** A centred dark menu row with a blue fill on the active speed. */
    private JButton speedItem(double value) {
        JButton item = new JButton(speedLabel(value) + "x") {
            @Override
            public Dimension getPreferredSize() {
                return new Dimension(120, 30);
            }

            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean selected = Math.abs(value - speedValue) < 0.001;
                    if (selected || getModel().isRollover()) {
                        g.setColor(selected ? SPEED_MENU_SELECTED : SPEED_MENU_HOVER);
                        g.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                    }
                } finally {
                    g.dispose();
                }
                super.paintComponent(graphics);
            }
        };
        item.setHorizontalAlignment(SwingConstants.CENTER);
        item.setForeground(SPEED_MENU_TEXT);
        item.setFont(Theme.font(Font.PLAIN, 12));
        item.setFocusPainted(false);
        item.setBorderPainted(false);
        item.setContentAreaFilled(false);
        item.setOpaque(false);
        item.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        item.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent event) {
                item.repaint();
            }

            @Override
            public void mouseExited(MouseEvent event) {
                item.repaint();
            }
        });
        item.addActionListener(event -> {
            actions.speedChanged(value);
            speedPopup.close();
        });
        return item;
    }

    private static Icon loopIcon(boolean enabled) {
        return Icons.refresh(16, enabled ? SPEED_ACTIVE : Color.WHITE);
    }

    private static JToggleButton loopControl() {
        Dimension size = new Dimension(38, 38);
        JToggleButton button = new JToggleButton(loopIcon(false)) {
            @Override
            public Dimension getPreferredSize() {
                return new Dimension(size);
            }

            @Override
            public Dimension getMinimumSize() {
                return new Dimension(size);
            }

            @Override
            public Dimension getMaximumSize() {
                return new Dimension(size);
            }

            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int diameter = Math.min(getWidth(), getHeight());
                    int left = (getWidth() - diameter) / 2;
                    int top = (getHeight() - diameter) / 2;
                    boolean rollover = getModel().isRollover();
                    g.setColor(isSelected() ? new Color(0x3E, 0xA6, 0xFF, 110)
                            : getModel().isPressed() ? new Color(255, 255, 255, 130)
                                    : rollover ? new Color(255, 255, 255, 90) : new Color(255, 255, 255, 30));
                    g.fillOval(left, top, diameter, diameter);
                    if (rollover) {
                        g.setColor(new Color(255, 255, 255, 160));
                        g.setStroke(new java.awt.BasicStroke(1.5f));
                        g.drawOval(left + 1, top + 1, diameter - 2, diameter - 2);
                    }
                } finally {
                    g.dispose();
                }
                super.paintComponent(graphics);
            }
        };
        button.setToolTipText("ループ再生");
        button.setForeground(Color.WHITE);
        button.setFocusPainted(false);
        button.setBorderPainted(false);
        button.setContentAreaFilled(false);
        button.setOpaque(false);
        button.setRolloverEnabled(true);
        button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        button.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent event) {
                button.repaint();
            }

            @Override
            public void mouseExited(MouseEvent event) {
                button.repaint();
            }
        });
        return button;
    }

    private static JButton control(Icon icon, String tooltip) {
        // Pin all three sizes: a toolbar row with a spacer otherwise stretches the wider buttons
        // into ellipses, which also pushed their icons away from the centre of the circle.
        Dimension size = new Dimension(38, 38);
        JButton button = new JButton(icon) {
            @Override
            public Dimension getPreferredSize() {
                return new Dimension(size);
            }

            @Override
            public Dimension getMinimumSize() {
                return new Dimension(size);
            }

            @Override
            public Dimension getMaximumSize() {
                return new Dimension(size);
            }

            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int diameter = Math.min(getWidth(), getHeight());
                    int left = (getWidth() - diameter) / 2;
                    int top = (getHeight() - diameter) / 2;
                    boolean rollover = getModel().isRollover();
                    g.setColor(getModel().isPressed() ? new Color(255, 255, 255, 130)
                            : rollover ? new Color(255, 255, 255, 90) : new Color(255, 255, 255, 30));
                    g.fillOval(left, top, diameter, diameter);
                    if (rollover) {
                        // The stroke is centred on its path, so inset it or the outer half is
                        // clipped by the component bounds.
                        g.setColor(new Color(255, 255, 255, 160));
                        g.setStroke(new java.awt.BasicStroke(1.5f));
                        g.drawOval(left + 1, top + 1, diameter - 2, diameter - 2);
                    }
                } finally {
                    g.dispose();
                }
                super.paintComponent(graphics);
            }
        };
        button.setToolTipText(tooltip);
        button.setForeground(Color.WHITE);
        button.setFocusPainted(false);
        button.setBorderPainted(false);
        button.setContentAreaFilled(false);
        button.setOpaque(false);
        button.setRolloverEnabled(true);
        button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        button.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent event) {
                button.repaint();
            }

            @Override
            public void mouseExited(MouseEvent event) {
                button.repaint();
            }
        });
        return button;
    }

    /** A caption box with a slash when subtitles are hidden. */
    private static Icon subtitleIcon(boolean visible) {
        Color color = visible ? Color.WHITE : new Color(0x9AA0A8);
        return new Icon() {
            @Override
            public void paintIcon(java.awt.Component component, Graphics graphics, int x, int y) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(color);
                    g.setStroke(new java.awt.BasicStroke(1.4f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
                    g.drawRoundRect(x + 1, y + 3, 18, 12, 3, 3);
                    g.drawLine(x + 4, y + 8, x + 16, y + 8);
                    g.drawLine(x + 4, y + 11, x + 12, y + 11);
                    if (!visible) {
                        g.setStroke(new java.awt.BasicStroke(1.6f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
                        g.drawLine(x + 1, y + 2, x + 19, y + 16);
                    }
                } finally {
                    g.dispose();
                }
            }

            @Override
            public int getIconWidth() {
                return 20;
            }

            @Override
            public int getIconHeight() {
                return 18;
            }
        };
    }

    /** A running figure for playback speed; blue whenever the speed differs from normal. */
    private static Icon speedIcon(double value) {
        return Icons.of("material-symbols-light:sprint-rounded", 22, value == 1 ? Color.WHITE : SPEED_ACTIVE);
    }

    private static Icon speaker(boolean muted) {
        return new Icon() {
            @Override
            public void paintIcon(java.awt.Component component, Graphics graphics, int x, int y) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(Color.WHITE);
                    java.awt.Polygon cone = new java.awt.Polygon();
                    cone.addPoint(x, y + 5);
                    cone.addPoint(x + 4, y + 5);
                    cone.addPoint(x + 9, y + 1);
                    cone.addPoint(x + 9, y + 13);
                    cone.addPoint(x + 4, y + 9);
                    cone.addPoint(x, y + 9);
                    g.fill(cone);
                    if (muted) {
                        g.setStroke(new java.awt.BasicStroke(1.5f));
                        g.drawLine(x + 11, y + 4, x + 16, y + 10);
                        g.drawLine(x + 16, y + 4, x + 11, y + 10);
                    } else {
                        g.drawArc(x + 9, y + 2, 6, 10, -60, 120);
                        g.drawArc(x + 9, y - 1, 10, 16, -55, 110);
                    }
                } finally {
                    g.dispose();
                }
            }

            @Override
            public int getIconWidth() {
                return 17;
            }

            @Override
            public int getIconHeight() {
                return 14;
            }
        };
    }

    private static String speedLabel(double value) {
        return value == Math.rint(value) ? String.format(Locale.ROOT, "%.1f", value) : String.format(Locale.ROOT, "%.2f", value);
    }

    private static String clock(double seconds) {
        long whole = (long) seconds;
        return String.format(Locale.ROOT, "%02d:%02d", whole / 60, whole % 60);
    }

    /**
     * A double-valued slider so the knob follows the pointer exactly. Swing's JSlider works on
     * integer values, which made the handle jump in visible steps, and its partial repaints left
     * the old knob behind.
     */
    private static final class Slider extends JComponent {

        /**
         * Half the knob width; the track is inset by this much so the knob stays inside the bar.
         */
        private static final int KNOB = 6;

        /** Height of the seek bar's pointer strip before its top and bottom insets are applied. */
        private static final int SEEK_STRIP = 48;

        /** Pixels trimmed from each edge of that strip, leaving room around the track. */
        private static final int SEEK_INSET = 4;

        private double minimum;

        private double maximum = 1;

        private double value;

        private boolean dragging;

        /** Chapter start positions as a fraction of the track; empty for other sliders. */
        private List<Double> marks = List.of();

        private final Runnable onChange;

        private final Runnable onRelease;

        /** Formats the value under the pointer; null disables the hover readout. */
        private final DoubleFunction<String> label;

        /** Notified when the pointer moves along the seek bar. */
        private final DoubleConsumer onHover;

        private boolean hovering;

        private int pointerX;

        /** Pixels the painted track is raised inside the component; zero for ordinary sliders. */
        private int trackOffset;

        private BufferedImage preview;

        private boolean previewPending;

        Slider(Runnable onChange, Runnable onRelease, DoubleFunction<String> label, DoubleConsumer onHover) {
            this.onChange = onChange;
            this.onRelease = onRelease;
            this.label = label;
            this.onHover = onHover;
            setOpaque(false);
            MouseAdapter pointer = new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent event) {
                    if (label != null) {
                        hovering = true;
                        pointerX = event.getX();
                        onHover.accept(hoveredFraction());
                        repaint();
                    }
                }

                @Override
                public void mouseExited(MouseEvent event) {
                    hovering = false;
                    if (onHover != null) {
                        onHover.accept(-1);
                    }
                    repaint();
                }

                @Override
                public void mouseMoved(MouseEvent event) {
                    if (label != null) {
                        pointerX = event.getX();
                        onHover.accept(hoveredFraction());
                        repaint();
                    }
                }

                @Override
                public void mousePressed(MouseEvent event) {
                    dragging = true;
                    pointerX = event.getX();
                    update(event.getX());
                }

                @Override
                public void mouseDragged(MouseEvent event) {
                    pointerX = event.getX();
                    if (onHover != null) {
                        onHover.accept(hoveredFraction());
                    }
                    update(event.getX());
                }

                @Override
                public void mouseReleased(MouseEvent event) {
                    dragging = false;
                    onRelease.run();
                }
            };
            addMouseListener(pointer);
            addMouseMotionListener(pointer);
        }

        void setRange(double min, double max) {
            minimum = min;
            maximum = max;
        }

        void marks(List<Double> positions) {
            marks = positions;
            repaint();
        }

        double value() {
            return value;
        }

        void value(double next) {
            double clamped = Math.max(minimum, Math.min(maximum, next));
            if (clamped == value) {
                return;
            }
            value = clamped;
            repaint();
        }

        boolean dragging() {
            return dragging;
        }

        void trackOffset(int pixels) {
            trackOffset = pixels;
        }

        /** Installs the still frame requested for the current hover position. */
        void preview(BufferedImage image) {
            preview = image;
            previewPending = false;
            repaint();
        }

        void previewPending(boolean pending) {
            previewPending = pending;
            repaint();
        }

        private double hoveredFraction() {
            double track = Math.max(1, getWidth() - 2 * KNOB);
            return Math.max(0, Math.min(1, (pointerX - KNOB) / track));
        }

        /**
         * Only the lower strip reacts to the pointer; the rest is reserved for the preview card.
         * The strip is inset on both edges so the track has a little breathing room.
         */
        @Override
        public boolean contains(int x, int y) {
            if (label == null) {
                return super.contains(x, y);
            }
            int height = getHeight();
            return y >= height - SEEK_STRIP + SEEK_INSET && y <= height - SEEK_INSET
                    && super.contains(x, y);
        }

        private void update(int x) {
            double track = Math.max(1, getWidth() - 2 * KNOB);
            double fraction = Math.max(0, Math.min(1, (x - KNOB) / track));
            double next = minimum + (maximum - minimum) * fraction;
            if (next != value) {
                value = next;
                repaint();
            }
            onChange.run();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                // No background fill: the video shows through the strip.
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int width = getWidth();
                int height = getHeight();
                // The track sits above the bottom edge so the hover readout has room above it.
                int trackY = height - 9 - trackOffset;
                int trackWidth = Math.max(1, width - 2 * KNOB);
                double fraction = maximum > minimum ? (value - minimum) / (maximum - minimum) : 0;
                double centre = KNOB + fraction * trackWidth;
                g.setColor(new Color(255, 255, 255, 90));
                g.fillRoundRect(KNOB, trackY - 2, trackWidth, 4, 3, 3);
                g.setColor(new Color(0x3EA6FF));
                g.fillRoundRect(KNOB, trackY - 2, (int) Math.round(centre - KNOB), 4, 3, 3);
                for (double mark : marks) {
                    int x = (int) Math.round(KNOB + mark * trackWidth);
                    g.setColor(new Color(0, 0, 0, 110));
                    g.fillRect(x - 1, trackY - 5, 3, 10);
                    g.setColor(new Color(255, 255, 255, 190));
                    g.fillRect(x, trackY - 4, 1, 8);
                }
                g.setColor(new Color(0x3EA6FF));
                g.fillOval((int) Math.round(centre) - KNOB, trackY - 6, 2 * KNOB, 2 * KNOB);
                if (hovering && label != null) {
                    String text = label.apply(hoveredFraction());
                    int cardWidth = 170;
                    int imageHeight = preview == null && !previewPending ? 0 : 96;
                    int cardHeight = imageHeight + 24;
                    int cardX = Math.max(0, Math.min(width - cardWidth, pointerX - cardWidth / 2));
                    int cardY = Math.max(0, trackY - 18 - cardHeight);
                    g.setColor(new Color(0, 0, 0, 210));
                    g.fillRoundRect(cardX, cardY, cardWidth, cardHeight, 8, 8);
                    if (preview != null) {
                        g.drawImage(preview, cardX + 3, cardY + 3, cardWidth - 6, imageHeight - 3, null);
                        g.setColor(new Color(255, 255, 255, 150));
                        g.drawRoundRect(cardX + 2, cardY + 2, cardWidth - 4, imageHeight - 1, 6, 6);
                    } else if (previewPending) {
                        g.setColor(new Color(60, 64, 70));
                        g.fillRoundRect(cardX + 3, cardY + 3, cardWidth - 6, imageHeight - 3, 6, 6);
                        g.setColor(new Color(150, 155, 162));
                        int cx = cardX + cardWidth / 2;
                        int cy = cardY + imageHeight / 2;
                        g.drawRoundRect(cx - 20, cy - 12, 40, 24, 4, 4);
                        for (int i = 0; i < 3; i++) {
                            g.fillRect(cx - 16 + i * 12, cy - 9, 3, 3);
                            g.fillRect(cx - 16 + i * 12, cy + 6, 3, 3);
                        }
                        g.drawLine(cx - 4, cy, cx + 4, cy);
                    }
                    g.setFont(Theme.font(Font.PLAIN, 12));
                    java.awt.FontMetrics metrics = g.getFontMetrics();
                    g.setColor(Color.WHITE);
                    g.drawString(text, cardX + (cardWidth - metrics.stringWidth(text)) / 2, cardY + cardHeight - 6);
                }
            } finally {
                g.dispose();
            }
        }
    }
}
