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

import static tuatha.de.danaan.action.DanaanActions.*;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import imagify.Imagify;
import laevatain.api.ComponentHelper;
import laevatain.component.ARXButton;
import laevatain.component.ARXDivider;
import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXLabel;
import laevatain.component.ARXPanel;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXTextArea;
import laevatain.component.ARXWrapLabel;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import laevatain.util.InspectorSupport;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.action.ActionId;
import tuatha.de.danaan.action.ActionSurface;
import tuatha.de.danaan.media.Photo;
import tuatha.de.danaan.util.ImageTransforms;

/**
 * The details panel shown next to the thumbnail grid.
 * <p>
 * The layout is one column: a preview of the picture, the title block with the quick facts, the
 * rating and actions, then the metadata sections and the editable caption. Everything below the
 * title is rebuilt for each selection, and the empty state takes over the whole panel when nothing
 * is selected.
 * </p>
 */
public final class PhotoInspector extends JPanel implements ComponentHelper<PhotoInspector> {

    /** User actions initiated from the inspector. */
    public interface Listener {
        void onOpen(Photo photo);

        void onReveal(Photo photo);

        void onFavorite(Photo photo, boolean favorite);

        void onRating(Photo photo, int rating);

        void onCaption(Photo photo, String caption);
    }

    /** Horizontal padding of the whole inspector. */
    private static final int PADDING = 16;

    /** The height of the preview strip; the picture covers it and is cropped at the edges. */
    private static final int PREVIEW_HEIGHT = 172;

    /** Corner radius of the preview and of the small chips. */
    private static final int PREVIEW_ARC = 14;

    /** The longest edge of the sharp preview kept in memory, twice the strip's usual size. */
    private static final int PREVIEW_MAX_EDGE = 640;

    /** How many sharp previews are kept around; each one is a few hundred kilobytes. */
    private static final int PREVIEW_CACHE_SIZE = 8;

    /** Least recently used sharp previews by photo key. */
    private static final Map<String, BufferedImage> PREVIEWS = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> eldest) {
            return size() > PREVIEW_CACHE_SIZE;
        }
    };

    /** Keys which are already being decoded, so a selection change does not queue them twice. */
    private static final Set<String> LOADING = ConcurrentHashMap.newKeySet();

    /** One background thread for every inspector; the work is short and infrequent. */
    private static final ExecutorService PREVIEW_LOADER = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "danaan-preview");
        thread.setDaemon(true);
        return thread;
    });

    private final ThumbnailCache cache;

    private final Preview preview = new Preview();

    private final ARXWrapLabel fileName = new ARXWrapLabel().wrapStyleWord(false)
            .font(Theme.font(Font.BOLD, 15)).color(Theme.TEXT);

    private final ARXWrapLabel folderName = new ARXWrapLabel()
            .font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);

    private final Chip formatChip = new Chip(Theme.ACCENT_SOFT, Theme.ACCENT);

    private final Chip durationChip = new Chip(Theme.ACCENT_SOFT, Theme.ACCENT);

    private final Chip archiveChip = new Chip(Theme.BACKGROUND, Theme.MUTED);

    private final ARXFlexPanel chips = new ARXFlexPanel().gap(6);

    private final ARXButton open;

    private final ARXButton favorite = new ARXButton((String) null, Icons.star(16, Theme.FAINT, false), ARXButton.Variant.SECONDARY, this::toggleFavorite);

    private final JButton[] stars = new JButton[5];

    private final ARXTextArea caption = new ARXTextArea(3, 0).wrapWords();

    private final ARXButton saveCaption = new ARXButton("保存", null, ARXButton.Variant.TINTED, this::commitCaption)
            .font(Theme.font(Font.PLAIN, 11)).focusable(true);

    private final JLabel dateValue = infoValue();

    private final JLabel modifiedValue = infoValue();

    private final JLabel dimensionsValue = infoValue();

    private final JLabel sizeValue = infoValue();

    private final JLabel cameraValue = infoValue();

    private final JLabel lensValue = infoValue();

    private final JLabel exposureValue = infoValue();

    private final JPanel cameraGrid = grid();

    private final ARXFlexPanel cameraBlock = new ARXFlexPanel().vertical().gap(6);

    private final JLabel archiveValue = infoValue();

    private final ARXFlexPanel archiveBlock = new ARXFlexPanel().vertical().gap(6);

    private final ARXFlexPanel content = new InspectorBody().vertical().gap(0).padding(PADDING, PADDING, 20, PADDING);

    private final ARXFlexPanel emptyState = new ARXFlexPanel().vertical().gap(8).padding(24);

    private final JScrollPane scroll;

    private Photo photo;

    private Listener listener = new Listener() {
        @Override
        public void onOpen(Photo photo) {
        }

        @Override
        public void onReveal(Photo photo) {
        }

        @Override
        public void onFavorite(Photo photo, boolean favorite) {
        }

        @Override
        public void onRating(Photo photo, int rating) {
        }

        @Override
        public void onCaption(Photo photo, String caption) {
        }
    };

    private boolean updating;

    /** Builds an inspector without preview loading, e.g. for tests. */
    public PhotoInspector() {
        this(null);
    }

    /**
     * @param cache the thumbnail cache used for the preview, or null to keep the placeholder
     */
    public PhotoInspector(ThumbnailCache cache) {
        this.cache = cache;
        layout(new MigLayout("insets 0, hideMode 3")).background(Theme.SIDEBAR).preferredSize(308, 600);
        content.setBackground(Theme.SIDEBAR);
        content.setOpaque(true);

        emptyState.setOpaque(true);
        emptyState.setBackground(Theme.SIDEBAR);
        emptyState.spacer();
        emptyState.add(new JLabel(Icons.image(40, Theme.FAINT)), "growx, alignx center");
        JLabel emptyTitle = new ARXLabel("写真を選択してください").font(Theme.font(Font.BOLD, 13)).color(Theme.TEXT);
        emptyState.add(emptyTitle, "growx, alignx center");
        JLabel emptyHint = new ARXLabel(
                "<html><div style='width:190px; text-align:center'>ライブラリから写真を選ぶと、<br>ここに詳細が表示されます。</div></html>")
                .font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);
        emptyState.add(emptyHint, "growx, alignx center");
        emptyState.spacer();

        // Preview
        content.add(preview, "growx");
        content.add(Box.createVerticalStrut(12));

        // Title block
        content.stretch(fileName);
        content.add(Box.createVerticalStrut(3));
        content.stretch(folderName);
        content.add(Box.createVerticalStrut(8));

        // Quick facts: format, duration, archive
        chips.add(formatChip);
        chips.add(durationChip);
        chips.add(archiveChip);
        content.stretch(chips);
        content.add(Box.createVerticalStrut(12));

        // Actions
        ARXFlexPanel actions = new ARXFlexPanel().gap(6);
        actions.setOpaque(false);
        actions.setAlignmentX(LEFT_ALIGNMENT);
        open = new ARXButton("開く", null, ARXButton.Variant.PRIMARY, () -> {
            if (photo != null) {
                listener.onOpen(photo);
            }
        }).font(Theme.font(Font.BOLD, 12)).focusable(true);
        favorite.setToolTipText("お気に入り");
        actions.grow(open);
        actions.add(favorite);
        content.stretch(actions);
        content.add(Box.createVerticalStrut(10));

        // Rating
        ARXFlexPanel rating = new ARXFlexPanel().gap(2);
        rating.setOpaque(false);
        rating.setAlignmentX(LEFT_ALIGNMENT);
        JLabel ratingLabel = new ARXLabel("評価");
        ratingLabel.setFont(Theme.font(Font.PLAIN, 11));
        ratingLabel.setForeground(Theme.MUTED);
        ratingLabel.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 7));
        rating.add(ratingLabel);
        for (int i = 0; i < stars.length; i++) {
            int value = i + 1;
            JButton star = new JButton(Icons.star(17, Theme.FAINT, false));
            star.setContentAreaFilled(false);
            star.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
            star.setFocusable(false);
            star.setToolTipText(value + " つ星");
            star.addActionListener(event -> setRating(value));
            star.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent event) {
                    if (star.isEnabled()) {
                        hoverStars(value);
                    }
                }

                @Override
                public void mouseExited(MouseEvent event) {
                    if (star.isEnabled()) {
                        updateStars(photo == null ? 0 : photo.rating());
                    }
                }
            });
            stars[i] = star;
            rating.add(star);
        }
        content.stretch(rating);
        content.add(Box.createVerticalStrut(14));

        content.add(new ARXDivider(), "growx");
        content.add(Box.createVerticalStrut(12));

        // Details
        content.stretch(sectionLabel("詳細"));
        content.add(Box.createVerticalStrut(6));
        JPanel details = grid();
        addRow(details, "撮影日", dateValue);
        addRow(details, "更新日時", modifiedValue);
        addRow(details, "サイズ", dimensionsValue);
        addRow(details, "容量", sizeValue);
        content.stretch(details);

        // Camera and exposure, hidden when the file carries no EXIF data
        cameraBlock.setOpaque(false);
        cameraBlock.add(Box.createVerticalStrut(14));
        cameraBlock.stretch(new ARXDivider());
        cameraBlock.add(Box.createVerticalStrut(12));
        cameraBlock.stretch(sectionLabel("カメラと露出"));
        cameraBlock.add(Box.createVerticalStrut(6));
        cameraBlock.stretch(cameraGrid);
        content.stretch(cameraBlock);

        // Archive origin, hidden for ordinary files
        archiveBlock.setOpaque(false);
        archiveBlock.add(Box.createVerticalStrut(14));
        archiveBlock.stretch(new ARXDivider());
        archiveBlock.add(Box.createVerticalStrut(12));
        archiveBlock.stretch(sectionLabel("格納先"));
        archiveBlock.add(Box.createVerticalStrut(6));
        JPanel archiveGrid = grid();
        addRow(archiveGrid, "アーカイブ", archiveValue);
        archiveBlock.stretch(archiveGrid);
        content.stretch(archiveBlock);

        content.add(Box.createVerticalStrut(14));
        content.add(new ARXDivider(), "growx");
        content.add(Box.createVerticalStrut(12));

        // Caption
        ARXFlexPanel captionHeader = new ARXFlexPanel().gap(0);
        captionHeader.setOpaque(false);
        captionHeader.add(sectionLabel("キャプション"));
        captionHeader.spacer();
        saveCaption.setEnabled(false);
        saveCaption.pill(64);
        captionHeader.add(saveCaption);
        content.stretch(captionHeader);
        content.add(Box.createVerticalStrut(6));
        caption.setFont(Theme.font(Font.PLAIN, 12));
        caption.setForeground(Theme.TEXT);
        caption.setBackground(Theme.BACKGROUND);
        caption.setBorder(BorderFactory.createEmptyBorder(7, 8, 7, 8));
        caption.setAlignmentX(LEFT_ALIGNMENT);
        caption.setMaximumSize(new Dimension(Integer.MAX_VALUE, 90));
        caption.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent event) {
                if (saveCaption.isEnabled()) {
                    commitCaption();
                }
            }
        });
        REGISTRY.on(caption, ActionSurface.LIBRARY_INSPECTOR, JComponent.WHEN_FOCUSED,
                () -> caption.isShowing() && caption.isEnabled())
                .bind(ActionId.LIBRARY_SAVE_CAPTION, () -> saveCaption.doClick());
        content.stretch(caption);

        // Footer
        content.add(Box.createVerticalStrut(12));
        ARXFlexPanel footer = new ARXFlexPanel().gap(0);
        footer.setOpaque(false);
        footer.setAlignmentX(LEFT_ALIGNMENT);
        JButton reveal = new JButton("エクスプローラーで表示", Icons.of("mdi:folder-open", 13, Theme.ACCENT));
        reveal.setFont(Theme.font(Font.PLAIN, 11));
        reveal.setContentAreaFilled(false);
        reveal.setForeground(Theme.ACCENT);
        reveal.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        reveal.setBorder(BorderFactory.createEmptyBorder(3, 0, 3, 0));
        reveal.addActionListener(event -> {
            if (photo != null) {
                listener.onReveal(photo);
            }
        });
        footer.add(reveal);
        content.stretch(footer);
        content.spacer();

        scroll = new ARXScrollPane(content);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(28);
        scroll.setBackground(Theme.SIDEBAR);
        add(scroll, "grow, push");
        // The empty state shares the single cell with the scroll body and swaps with it.
        add(emptyState, "cell 0 0, grow, push");

        DocumentListener changed = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                updateSaveState();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                updateSaveState();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                updateSaveState();
            }
        };
        caption.getDocument().addDocumentListener(changed);
        show(null);
        InspectorSupport.register(this);
    }

    public void setListener(Listener listener) {
        this.listener = listener == null ? this.listener : listener;
    }

    /**
     * Shows a photo, or clears the inspector.
     *
     * @param photo the selected photo, or null
     */
    public void show(Photo photo) {
        this.photo = photo;
        updating = true;
        try {
            if (photo == null) {
                preview.setPhoto(null, null);
                fileName.setSource("写真を選択してください");
                fileName.setToolTipText(null);
                fileName.setForeground(Theme.MUTED);
                folderName.setSource(" ");
                folderName.setToolTipText(null);
                formatChip.setText("");
                durationChip.setText("");
                archiveChip.setText("");
                dateValue.setText("—");
                modifiedValue.setText("—");
                dimensionsValue.setText("—");
                sizeValue.setText("—");
                caption.setText("");
                caption.setEnabled(false);
                saveCaption.setEnabled(false);
                open.setText("開く");
                open.setEnabled(false);
                favorite.setEnabled(false);
                favorite.setIcon(Icons.star(16, Theme.FAINT, false));
                favorite.variant(ARXButton.Variant.SECONDARY);
                favorite.setToolTipText("お気に入り");
                for (JButton star : stars) {
                    star.setEnabled(false);
                    star.setIcon(Icons.star(17, Theme.FAINT, false));
                }
                cameraBlock.setVisible(false);
                archiveBlock.setVisible(false);
            } else {
                preview.setPhoto(photo, cache);
                fileName.setSource(photo.fileName());
                fileName.setToolTipText(photo.fileName());
                fileName.setForeground(Theme.TEXT);
                folderName.setSource(shorten(photo.folderPath(), 40));
                folderName.setToolTipText(photo.folderPath());
                formatChip.setText(photo.formatLabel());
                durationChip.setText(photo.durationLabel().isEmpty() ? "" : "動画 " + photo.durationLabel());
                archiveChip.setText(photo.archived() ? "アーカイブ" : "");
                dateValue.setText(photo.capturedLabel());
                modifiedValue.setText(photo.modifiedLabel());
                dimensionsValue.setText(photo.dimensionsLabel());
                sizeValue.setText(photo.sizeLabel());
                boolean camera = hasCamera(photo);
                cameraGrid.removeAll();
                if (photo.cameraLabel() != null) {
                    cameraValue.setText(html(photo.cameraLabel(), 190));
                    addRow(cameraGrid, "カメラ", cameraValue);
                }
                if (photo.lens() != null) {
                    lensValue.setText(html(photo.lens(), 190));
                    addRow(cameraGrid, "レンズ", lensValue);
                }
                String exposure = exposure(photo);
                if (!exposure.isEmpty()) {
                    exposureValue.setText(exposure);
                    addRow(cameraGrid, "露出", exposureValue);
                }
                cameraGrid.revalidate();
                cameraGrid.repaint();
                cameraBlock.setVisible(camera);
                archiveValue.setText(photo.archived() ? html(photo.entryName() == null ? photo.archivePath() : photo.entryName(), 190) : "");
                archiveValue.setToolTipText(photo.archived() ? photo.archivePath() : null);
                archiveBlock.setVisible(photo.archived());
                caption.setText(photo.caption() == null ? "" : photo.caption());
                caption.setEnabled(true);
                open.setText(photo.isVideo() ? "再生" : "開く");
                open.setEnabled(true);
                favorite.setEnabled(true);
                favorite.setIcon(Icons.star(16, photo.favorite() ? Theme.GOLD : Theme.FAINT, photo.favorite()));
                favorite.variant(photo.favorite() ? ARXButton.Variant.TINTED : ARXButton.Variant.SECONDARY);
                favorite.setToolTipText(photo.favorite() ? "お気に入りを解除" : "お気に入り");
                updateStars(photo.rating());
                for (JButton star : stars) {
                    star.setEnabled(true);
                }
                saveCaption.setEnabled(false);
            }
            scroll.setVisible(photo != null);
            emptyState.setVisible(photo == null);
        } finally {
            updating = false;
        }
        revalidate();
        repaint();
    }

    /** Whether a photo carries anything for the camera section. */
    private static boolean hasCamera(Photo photo) {
        return photo.cameraLabel() != null || photo.lens() != null || photo.exposure() != null
                || photo.aperture() != null || photo.iso() != null || photo.focalLength() != null;
    }

    private void updateStars(int rating) {
        for (int i = 0; i < stars.length; i++) {
            stars[i].setIcon(Icons.star(17, i < rating ? Theme.GOLD : Theme.FAINT, i < rating));
        }
    }

    private void hoverStars(int rating) {
        for (int i = 0; i < stars.length; i++) {
            stars[i].setIcon(Icons.star(17, i < rating ? Theme.GOLD : Theme.FAINT, i < rating));
        }
    }

    private void toggleFavorite() {
        if (photo == null) {
            return;
        }
        Photo updated = photo.withFavorite(!photo.favorite());
        show(updated);
        listener.onFavorite(updated, updated.favorite());
    }

    private void setRating(int rating) {
        if (photo == null) {
            return;
        }
        int value = photo.rating() == rating ? 0 : rating;
        Photo updated = photo.withRating(value);
        show(updated);
        listener.onRating(updated, value);
    }

    private void commitCaption() {
        if (photo == null) {
            return;
        }
        String value = caption.getText().trim();
        Photo updated = photo.withCaption(value.isEmpty() ? null : value);
        show(updated);
        saveCaption.setEnabled(false);
        listener.onCaption(updated, value);
    }

    private void updateSaveState() {
        if (updating || photo == null) {
            return;
        }
        String current = photo.caption() == null ? "" : photo.caption();
        saveCaption.setEnabled(!current.equals(caption.getText().trim()));
    }

    private String exposure(Photo photo) {
        StringBuilder builder = new StringBuilder();
        if (photo.exposure() != null) {
            builder.append(photo.exposure());
        }
        if (photo.aperture() != null) {
            if (builder.length() > 0) {
                builder.append("  ·  ");
            }
            builder.append("f/").append(trim(photo.aperture()));
        }
        if (photo.iso() != null) {
            if (builder.length() > 0) {
                builder.append("  ·  ");
            }
            builder.append("ISO ").append(photo.iso());
        }
        if (photo.focalLength() != null) {
            if (builder.length() > 0) {
                builder.append("  ·  ");
            }
            builder.append(trim(photo.focalLength())).append(" mm");
        }
        return builder.length() == 0 ? "" : html(builder.toString(), 190);
    }

    private static String trim(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }

    private static ARXLabel sectionLabel(String text) {
        ARXLabel label = new ARXLabel(text);
        label.setFont(Theme.font(Font.BOLD, 11));
        label.setForeground(Theme.MUTED);
        return label;
    }

    private static JPanel grid() {
        JPanel panel = new ARXPanel(new MigLayout("insets 0, fillx, gap 4 8, hideMode 3"));
        panel.setOpaque(false);
        return panel;
    }

    private static void addRow(JPanel panel, String label, JLabel value) {
        JLabel name = new ARXLabel(label);
        name.setFont(Theme.font(Font.PLAIN, 11));
        name.setForeground(Theme.MUTED);
        name.setPreferredSize(new Dimension(56, 17));
        panel.add(name, "aligny top");
        panel.add(value, "growx, aligny top, wrap");
    }

    private static JLabel infoValue() {
        return new ARXLabel("—").font(Theme.font(Font.PLAIN, 12)).color(Theme.TEXT);
    }

    /** A small rounded badge for the quick facts under the title. */
    private static final class Chip extends JLabel {

        private final Color fill;

        Chip(Color fill, Color foreground) {
            super("");
            this.fill = fill;
            setForeground(foreground);
            setFont(Theme.font(Font.BOLD, 10));
            setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
            setOpaque(false);
        }

        @Override
        public void setText(String text) {
            super.setText(text);
            setVisible(text != null && !text.isEmpty());
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(fill);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
            } finally {
                g.dispose();
            }
            super.paintComponent(graphics);
        }
    }

    /** The picture at the top: the cached thumbnail cropped to the strip, or a placeholder. */
    private final class Preview extends JComponent {

        private BufferedImage image;

        /** Bumped for every selection so late loads from an old photo are dropped. */
        private long generation;

        /** Whether {@link #image} is already the sharp preview rather than the thumbnail. */
        private boolean sharp;

        Preview() {
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText("開く");
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    if (photo != null) {
                        listener.onOpen(photo);
                    }
                }
            });
        }

        /**
         * Shows the photo: the cached thumbnail first so the strip fills at once, then the sharp
         * preview decoded from the original file.
         */
        void setPhoto(Photo photo, ThumbnailCache cache) {
            long current = ++generation;
            image = null;
            sharp = false;
            repaint();
            if (photo == null) {
                return;
            }
            if (photo.catalogued() && cache != null) {
                long id = photo.id();
                long modified = photo.modifiedAt();
                BufferedImage thumbnail = cache.get(id, modified);
                if (thumbnail != null) {
                    image = thumbnail;
                } else {
                    cache.request(id, modified, () -> {
                        if (generation == current && !sharp) {
                            image = cache.get(id, modified);
                            repaint();
                        }
                    });
                }
            }
            // The sharp preview reads the original file; archive entries and videos have no
            // decodable file behind their synthetic path, so the thumbnail stays.
            if (!photo.archived() && !photo.isVideo()) {
                String key = previewKey(photo);
                BufferedImage cached = cachedPreview(key);
                if (cached != null) {
                    sharp = true;
                    image = cached;
                } else if (LOADING.add(key)) {
                    PREVIEW_LOADER.execute(() -> {
                        try {
                            BufferedImage loaded = readPreview(photo);
                            if (loaded != null) {
                                cachePreview(key, loaded);
                                SwingUtilities.invokeLater(() -> {
                                    if (generation == current) {
                                        sharp = true;
                                        image = loaded;
                                        repaint();
                                    }
                                });
                            }
                        } finally {
                            LOADING.remove(key);
                        }
                    });
                }
            }
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(280, PREVIEW_HEIGHT);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, PREVIEW_HEIGHT);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                int width = getWidth();
                int height = getHeight();
                g.setColor(Theme.BACKGROUND);
                g.fillRoundRect(0, 0, width, height, PREVIEW_ARC, PREVIEW_ARC);
                g.setClip(new RoundRectangle2D.Float(0, 0, width, height, PREVIEW_ARC, PREVIEW_ARC));
                if (image != null) {
                    double scale = Math.max((double) width / image.getWidth(), (double) height / image.getHeight());
                    int scaledWidth = (int) Math.round(image.getWidth() * scale);
                    int scaledHeight = (int) Math.round(image.getHeight() * scale);
                    // A quarter from the top keeps faces and horizons in view when cropping.
                    int x = (width - scaledWidth) / 2;
                    int y = (int) Math.round((height - scaledHeight) * 0.25);
                    g.drawImage(image, x, y, scaledWidth, scaledHeight, null);
                } else {
                    Icon placeholder = Icons.image(36, Theme.FAINT);
                    placeholder.paintIcon(this, g, (width - placeholder.getIconWidth()) / 2,
                            (height - placeholder.getIconHeight()) / 2);
                }
                g.setClip(null);
                g.setColor(Theme.BORDER);
                g.drawRoundRect(0, 0, width - 1, height - 1, PREVIEW_ARC, PREVIEW_ARC);
            } finally {
                g.dispose();
            }
        }
    }

    /** The scroll body follows the viewport width, so wrapped text never widens the inspector. */
    private static final class InspectorBody extends ARXFlexPanel implements Scrollable {

        private static final int SCROLL_STEP = 28;

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return SCROLL_STEP;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(SCROLL_STEP, visible.height - SCROLL_STEP);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    /** Identifies one decoded preview; the modification time drops it after the file changes. */
    private static String previewKey(Photo photo) {
        return photo.id() + ":" + photo.modifiedAt();
    }

    private static BufferedImage cachedPreview(String key) {
        synchronized (PREVIEWS) {
            return PREVIEWS.get(key);
        }
    }

    private static void cachePreview(String key, BufferedImage image) {
        synchronized (PREVIEWS) {
            PREVIEWS.put(key, image);
        }
    }

    /**
     * Decodes a preview-sized copy of the original file. JPEGs are subsampled while decoding, so a
     * 20 megapixel photo never becomes a full-resolution array, and the result is reduced twice:
     * a cheap halving pass first, then the sharp Catmull-Rom filter.
     *
     * @param photo the photo to read
     * @return the oriented preview, or null when the format cannot be decoded
     */
    private static BufferedImage readPreview(Photo photo) {
        try {
            int longest = Math.max(photo.width(), photo.height());
            int denom = longest <= 1600 ? 1 : longest <= 3200 ? 2 : longest <= 6400 ? 4 : 8;
            BufferedImage decoded = Imagify.readScaled(photo.path(), 1, denom).toBufferedImage();
            if (decoded == null) {
                return null;
            }
            BufferedImage oriented = ImageTransforms.orient(decoded, photo.orientation());
            return ImageTransforms.scale(ImageTransforms.downscale(oriented, PREVIEW_MAX_EDGE * 2), PREVIEW_MAX_EDGE);
        } catch (RuntimeException | LinkageError e) {
            // An unsupported or broken file keeps the thumbnail instead of failing the selection.
            return null;
        }
    }

    private static String html(String text, int width) {
        return "<html><body style='width:" + width + "px'>" + escape(text) + "</body></html>";
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String shorten(String text, int length) {
        if (text == null || text.length() <= length) {
            return text == null ? "" : text;
        }
        int side = Math.max(4, (length - 1) / 2);
        return text.substring(0, side) + "…" + text.substring(text.length() - side);
    }
}
