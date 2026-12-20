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

import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;

import laevatain.component.ARXComboBox;
import laevatain.component.ARXDialog;
import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXLabel;
import laevatain.component.ARXPanel;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXTextArea;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.media.AiImageEditor;
import tuatha.de.danaan.media.Photo;
import tuatha.de.danaan.setting.AiEditSettings;

/**
 * Collects one natural-language instruction and runs it as an AI edit.
 * <p>
 * The dialog only reports what the agent prints and where the result went; the actual work
 * happens on a background thread through {@link AiImageEditor}, which keeps the original file
 * untouched.
 * </p>
 */
public final class AiEditDialog {

    /** The height of the preview strip. */
    private static final int PREVIEW_HEIGHT = 170;

    /** The entry which keeps the configured default model. */
    private static final String DEFAULT_MODEL = "既定モデル";

    private final Photo photo;

    private final ARXTextArea instruction = new ARXTextArea(4, 0).wrapWords();

    private final ARXComboBox<String> model = new ARXComboBox<>();

    private final ARXLabel status = new ARXLabel();

    private final JTextArea log = new JTextArea(6, 40);

    private final ARXScrollPane logScroll = new ARXScrollPane(log);

    private boolean running;

    private AiEditDialog(Photo photo) {
        this.photo = photo;
    }

    /**
     * Opens the editor over the owning component.
     *
     * @param owner the component the dialog is centred over
     * @param photo the source photo, never modified
     * @param preview a picture of the photo for the header, or null
     * @param saved receives the saved image after a successful run
     */
    public static ARXDialog show(Component owner, Photo photo, BufferedImage preview, Consumer<Path> saved) {
        if (owner == null || photo == null) {
            throw new IllegalArgumentException("An owner and a photo are required");
        }
        AiEditDialog form = new AiEditDialog(photo);
        ARXDialog dialog = new ARXDialog(owner, form.content(preview))
                .title("AI編集")
                .icon(Icons.pencil(18, Theme.MUTED))
                .topAligned()
                .gap(8)
                .size(560, -1)
                .focusCancellation();
        dialog.confirmIf("実行", Icons.pencil(14, Theme.MUTED), () -> {
            form.start(dialog, saved);
            return false;
        });
        dialog.show();
        return dialog;
    }

    private ARXPanel content(BufferedImage preview) {
        ARXPanel body = new ARXPanel(new MigLayout("insets 2, fillx, wrap 1, gap 8, hideMode 3", "[grow,fill]"));
        body.setOpaque(false);

        body.add(new Preview(preview), "h " + PREVIEW_HEIGHT + "!, growx");

        ARXLabel name = new ARXLabel(photo.fileName()).font(Theme.font(Font.BOLD, 12)).color(Theme.TEXT);
        body.add(name);

        ARXLabel hint = new ARXLabel("元の写真は変更されません。編集結果は元のフォルダに別ファイルとして保存されます。")
                .font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);
        body.add(hint);

        body.add(fieldLabel("編集内容"));
        instruction.setFont(Theme.font(Font.PLAIN, 13));
        instruction.setForeground(Theme.TEXT);
        instruction.setBackground(Theme.BACKGROUND);
        instruction.setBorder(BorderFactory.createEmptyBorder(7, 8, 7, 8));
        instruction.setToolTipText("例: 空の色をもっと青く、全体的に明るく");
        body.add(instruction, "growx");

        // The model list comes from OpenCode itself; the default entry keeps the configured one.
        model.setFont(Theme.font(Font.PLAIN, 12));
        model.addItem(DEFAULT_MODEL);
        model.setSelectedItem(DEFAULT_MODEL);
        loadModels();
        ARXFlexPanel modelRow = new ARXFlexPanel().gap(8);
        modelRow.setOpaque(false);
        modelRow.add(fieldLabel("モデル"));
        modelRow.add(model, "growx, pushx");
        body.add(modelRow, "growx");

        status.setFont(Theme.font(Font.PLAIN, 11));
        status.setForeground(Theme.MUTED);
        body.add(status);

        log.setEditable(false);
        log.setFont(Theme.font(Font.PLAIN, 11));
        log.setForeground(Theme.MUTED);
        log.setBackground(Theme.BACKGROUND);
        log.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        logScroll.setBorder(BorderFactory.createEmptyBorder());
        logScroll.setVisible(false);
        body.add(logScroll, "h 130!, growx");
        return body;
    }

    private static JLabel fieldLabel(String text) {
        JLabel label = new ARXLabel(text);
        label.setFont(Theme.font(Font.BOLD, 11));
        label.setForeground(Theme.MUTED);
        return label;
    }

    /** Fills the picker with the models OpenCode knows, off the event dispatch thread. */
    private void loadModels() {
        Thread loader = new Thread(() -> {
            List<String> names = AiImageEditor.models();
            if (names.isEmpty()) {
                return;
            }
            SwingUtilities.invokeLater(() -> {
                String preferred = AiEditSettings.get().model.get();
                for (String name : names) {
                    model.addItem(name);
                }
                if (preferred != null && !preferred.isBlank() && names.contains(preferred.trim())) {
                    model.setSelectedItem(preferred.trim());
                }
            });
        }, "danaan-ai-models");
        loader.setDaemon(true);
        loader.start();
    }

    /** Starts the background run; the dialog closes itself when the result is saved. */
    private void start(ARXDialog dialog, Consumer<Path> saved) {
        if (running) {
            return;
        }
        String text = instruction.getText().trim();
        if (text.isEmpty()) {
            instruction.requestFocusInWindow();
            return;
        }
        running = true;
        instruction.setEnabled(false);
        model.setEnabled(false);
        logScroll.setVisible(true);
        dialog.relayout();
        status.setForeground(Theme.ACCENT);
        status.setText("opencode を実行中… 完了すると自動で保存されます。");
        Object selection = model.getSelectedItem();
        String chosen = selection == null || DEFAULT_MODEL.equals(selection) ? null : selection.toString();
        Thread worker = new Thread(() -> {
            try {
                Path result = AiImageEditor.edit(photo, text, chosen, line -> SwingUtilities.invokeLater(() -> append(line)));
                SwingUtilities.invokeLater(() -> {
                    running = false;
                    append("保存しました: " + result);
                    dialog.close();
                    if (saved != null) {
                        saved.accept(result);
                    }
                });
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> {
                    running = false;
                    instruction.setEnabled(true);
                    model.setEnabled(true);
                    status.setForeground(Theme.DANGER);
                    status.setText("失敗しました: " + (e.getMessage() == null ? e.toString() : e.getMessage()));
                    append(e.toString());
                });
            }
        }, "danaan-ai-edit");
        worker.setDaemon(true);
        worker.start();
    }

    /** Appends one output line, keeping the log bounded. */
    private void append(String line) {
        log.append(line == null ? "" : line);
        log.append("\n");
        int excess = log.getDocument().getLength() - 20000;
        if (excess > 0) {
            log.replaceRange("", 0, excess);
        }
        log.setCaretPosition(log.getDocument().getLength());
    }

    /** The photo header: the image covered into the strip, anchored a quarter from the top. */
    private static final class Preview extends JComponent {

        private static final int ARC = 12;

        private final BufferedImage image;

        Preview(BufferedImage image) {
            this.image = image;
            setOpaque(false);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(400, PREVIEW_HEIGHT);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                int width = getWidth();
                int height = getHeight();
                g.setColor(Theme.BACKGROUND);
                g.fillRoundRect(0, 0, width, height, ARC, ARC);
                g.setClip(new RoundRectangle2D.Float(0, 0, width, height, ARC, ARC));
                if (image != null) {
                    double scale = Math.max((double) width / image.getWidth(), (double) height / image.getHeight());
                    int scaledWidth = (int) Math.round(image.getWidth() * scale);
                    int scaledHeight = (int) Math.round(image.getHeight() * scale);
                    g.drawImage(image, (width - scaledWidth) / 2, (int) Math.round((height - scaledHeight) * 0.25),
                            scaledWidth, scaledHeight, null);
                } else {
                    Icon placeholder = Icons.image(36, Theme.FAINT);
                    placeholder.paintIcon(this, g, (width - placeholder.getIconWidth()) / 2,
                            (height - placeholder.getIconHeight()) / 2);
                }
                g.setClip(null);
                g.setColor(Theme.BORDER);
                g.drawRoundRect(0, 0, width - 1, height - 1, ARC, ARC);
            } finally {
                g.dispose();
            }
        }
    }
}
