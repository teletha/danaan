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

import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ScrollPaneConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import laevatain.api.ComponentHelper;
import laevatain.component.ARXButton;
import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXLabel;
import laevatain.component.ARXPanel;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXTextArea;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import laevatain.util.InspectorSupport;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.action.ActionId;
import tuatha.de.danaan.action.ActionSurface;
import tuatha.de.danaan.media.Photo;

/**
 * The details panel shown next to the thumbnail grid.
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
    private final JLabel fileName = new ARXLabel()
            .font(Theme.font(Font.BOLD, 16)).color(Theme.TEXT).alignmentX(LEFT_ALIGNMENT);
    private final JLabel folderName = new ARXLabel()
            .font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED).alignmentX(LEFT_ALIGNMENT);
    private final JLabel dateValue = infoValue();
    private final JLabel dimensionsValue = infoValue();
    private final JLabel sizeValue = infoValue();
    private final JLabel cameraValue = infoValue();
    private final JLabel lensValue = infoValue();
    private final JLabel exposureValue = infoValue();
    private final ARXTextArea caption = new ARXTextArea(3, 0).wrapWords();
    private final JButton saveCaption = new ARXButton("保存", null, ARXButton.Variant.SECONDARY, this::commitCaption)
            .font(Theme.font(Font.PLAIN, 11)).focusable(true);
    private final JButton favorite = new ARXButton("お気に入り", null, ARXButton.Variant.SECONDARY, this::toggleFavorite)
            .font(Theme.font(Font.PLAIN, 12)).focusable(true);
    private final JButton open;
    private final JButton[] stars = new JButton[5];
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
    public PhotoInspector() {
        layout(new MigLayout("insets 0, hideMode 3")).background(Theme.SIDEBAR).preferredSize(308, 600);
        ARXFlexPanel body = new ARXFlexPanel().vertical().gap(0).padding(14, 16, 18, 16);
        body.setBackground(Theme.SIDEBAR);
        body.setOpaque(true);
        body.add(fileName);
        body.add(Box.createVerticalStrut(4));
        body.add(folderName);
        body.add(Box.createVerticalStrut(12));
        ARXFlexPanel actions = new ARXFlexPanel().gap(6);
        actions.setOpaque(false);
        actions.setAlignmentX(LEFT_ALIGNMENT);
        open = new ARXButton("開く", null, ARXButton.Variant.PRIMARY, () -> {
            if (photo != null) {
                listener.onOpen(photo);
            }
        }).font(Theme.font(Font.BOLD, 12)).focusable(true);
        actions.add(open);
        actions.add(favorite);
        body.stretch(actions);
        body.add(Box.createVerticalStrut(10));
        ARXFlexPanel rating = new ARXFlexPanel().gap(1);
        rating.setOpaque(false);
        rating.setAlignmentX(LEFT_ALIGNMENT);
        JLabel ratingLabel = new ARXLabel("評価");
        ratingLabel.setFont(Theme.font(Font.PLAIN, 11));
        ratingLabel.setForeground(Theme.MUTED);
        ratingLabel.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 7));
        rating.add(ratingLabel);
        for (int i = 0; i < stars.length; i++) {
            int value = i + 1;
            JButton star = new JButton(Icons.star(16, Theme.FAINT, false));
            star.setContentAreaFilled(false);
            star.setBorder(BorderFactory.createEmptyBorder(2, 3, 2, 3));
            star.setFocusable(false);
            star.setToolTipText(value + " つ星");
            star.addActionListener(event -> setRating(value));
            stars[i] = star;
            rating.add(star);
        }
        body.stretch(rating);
        body.add(Box.createVerticalStrut(10));
        JPanel info = new ARXPanel(new MigLayout("insets 0 0 6 0, gap 8 6, fillx, hideMode 3"));
        info.setOpaque(false);
        info.setAlignmentX(LEFT_ALIGNMENT);
        addInfo(info, "撮影日", dateValue);
        addInfo(info, "サイズ", dimensionsValue);
        addInfo(info, "容量", sizeValue);
        addInfo(info, "カメラ", cameraValue);
        addInfo(info, "レンズ", lensValue);
        addInfo(info, "露出", exposureValue);
        body.stretch(info);
        body.add(Box.createVerticalStrut(12));
        JLabel captionLabel = new ARXLabel("キャプション");
        captionLabel.setFont(Theme.font(Font.BOLD, 11));
        captionLabel.setForeground(Theme.MUTED);
        captionLabel.setAlignmentX(LEFT_ALIGNMENT);
        body.add(captionLabel);
        body.add(Box.createVerticalStrut(5));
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
        body.stretch(caption);
        body.add(Box.createVerticalStrut(6));
        saveCaption.setEnabled(false);
        saveCaption.setAlignmentX(LEFT_ALIGNMENT);
        body.add(saveCaption);
        body.add(Box.createVerticalStrut(12));
        ARXFlexPanel footer = new ARXFlexPanel().gap(0);
        footer.setOpaque(false);
        footer.setAlignmentX(LEFT_ALIGNMENT);
        JButton reveal = new JButton("エクスプローラーで表示");
        reveal.setFont(Theme.font(Font.PLAIN, 11));
        reveal.setContentAreaFilled(false);
        reveal.setForeground(Theme.ACCENT);
        reveal.setBorder(BorderFactory.createEmptyBorder(3, 0, 3, 0));
        reveal.addActionListener(event -> {
            if (photo != null) {
                listener.onReveal(photo);
            }
        });
        footer.add(reveal);
        body.stretch(footer);
        body.spacer();
        JScrollPane scroll = new ARXScrollPane(body);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(28);
        scroll.setBackground(Theme.SIDEBAR);
        add(scroll, "grow, push");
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
                fileName.setText("写真を選択してください");
                fileName.setForeground(Theme.MUTED);
                folderName.setText(" ");
                dateValue.setText("—");
                dimensionsValue.setText("—");
                sizeValue.setText("—");
                cameraValue.setText("—");
                lensValue.setText("—");
                exposureValue.setText("—");
                caption.setText("");
                caption.setEnabled(false);
                saveCaption.setEnabled(false);
                open.setEnabled(false);
                favorite.setEnabled(false);
                favorite.setText("お気に入り");
                favorite.setIcon(Icons.star(15, Theme.FAINT, false));
                for (JButton star : stars) {
                    star.setEnabled(false);
                    star.setIcon(Icons.star(16, Theme.FAINT, false));
                }
            } else {
                fileName.setText(html(photo.fileName(), 255));
                fileName.setForeground(Theme.TEXT);
                folderName.setText(shorten(photo.folderPath(), 40));
                folderName.setToolTipText(photo.folderPath());
                dateValue.setText(photo.capturedLabel());
                String duration = photo.durationLabel().isEmpty() ? "" : photo.durationLabel() + "  ·  ";
                dimensionsValue.setText(duration + photo.dimensionsLabel() + "  ·  " + photo.formatLabel());
                sizeValue.setText(photo.sizeLabel());
                cameraValue.setText(photo.cameraLabel() == null ? "—" : html(photo.cameraLabel(), 170));
                lensValue.setText(photo.lens() == null ? "—" : html(photo.lens(), 170));
                exposureValue.setText(exposure(photo));
                caption.setText(photo.caption() == null ? "" : photo.caption());
                caption.setEnabled(true);
                open.setEnabled(true);
                favorite.setEnabled(true);
                favorite.setText(photo.favorite() ? "お気に入り済み" : "お気に入り");
                favorite.setIcon(Icons.star(15, photo.favorite() ? Theme.GOLD : Theme.FAINT, photo.favorite()));
                updateStars(photo.rating());
                for (JButton star : stars) {
                    star.setEnabled(true);
                }
                saveCaption.setEnabled(false);
            }
        } finally {
            updating = false;
        }
        revalidate();
        repaint();
    }
    private void updateStars(int rating) {
        for (int i = 0; i < stars.length; i++) {
            stars[i].setIcon(Icons.star(16, i < rating ? Theme.GOLD : Theme.FAINT, i < rating));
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
        return builder.length() == 0 ? "—" : html(builder.toString(), 175);
    }
    private static String trim(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }
    private static void addInfo(JPanel panel, String label, JLabel value) {
        JLabel name = new ARXLabel(label);
        name.setFont(Theme.font(Font.PLAIN, 11));
        name.setForeground(Theme.MUTED);
        name.setPreferredSize(new Dimension(52, 17));
        panel.add(name, "aligny top");
        panel.add(value, "growx, aligny top, wrap");
    }
    private static JLabel infoValue() {
        return new ARXLabel("—").font(Theme.font(Font.PLAIN, 12)).color(Theme.TEXT);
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
