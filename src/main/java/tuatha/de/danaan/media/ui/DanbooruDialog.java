/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.media.ui;

import java.awt.Component;
import java.awt.Font;
import java.nio.file.Path;
import java.util.function.Consumer;

import javax.swing.JLabel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import laevatain.component.ARXComboBox;
import laevatain.component.ARXDialog;
import laevatain.component.ARXLabel;
import laevatain.component.ARXPanel;
import laevatain.component.ARXToggle;
import laevatain.component.ARXTextField;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.media.DanbooruImporter;

/** Collects the single tag and rating used for one Danbooru download. */
public final class DanbooruDialog {

    /** What the user chose; null when the dialog was cancelled. */
    public record Request(String tag, DanbooruImporter.Rating rating, int count, boolean resetProgress) {
    }

    private final ARXTextField tag = new ARXTextField("");

    private final ARXComboBox<DanbooruImporter.Rating> rating = new ARXComboBox<>(DanbooruImporter.Rating.values());

    private final ARXComboBox<Integer> count = new ARXComboBox<>(new Integer[] {10, 30, 50, 100, 300, 500, 1000});

    private final ARXToggle resetProgress = new ARXToggle(false);

    private final JLabel destination = new ARXLabel();

    private final Path root;

    private final String initialTag;

    private DanbooruDialog(Path root, String initialTag) {
        this.root = root;
        this.initialTag = initialTag;
    }

    private ARXPanel content() {
        ARXPanel body = new ARXPanel(new MigLayout("insets 8 4 8 4, gap 8 12, hideMode 3",
                "[right]80[grow,fill]"));
        body.background(Theme.SURFACE);

        tag.setFont(Theme.font(Font.PLAIN, 13));
        tag.setPreferredSize(new java.awt.Dimension(300, 30));
        if (initialTag != null && !initialTag.isBlank()) {
            tag.setText(initialTag.trim());
        }
        tag.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { updateDestination(); }
            @Override public void removeUpdate(DocumentEvent event) { updateDestination(); }
            @Override public void changedUpdate(DocumentEvent event) { updateDestination(); }
        });
        rating.setFont(Theme.font(Font.PLAIN, 13));
        rating.setPreferredSize(new java.awt.Dimension(180, 30));
        rating.setSelectedItem(DanbooruImporter.Rating.NONE);
        count.setFont(Theme.font(Font.PLAIN, 13));
        count.setPreferredSize(new java.awt.Dimension(90, 30));
        count.setSelectedItem(30);
        count.setToolTipText("取得する画像の枚数");
        resetProgress.setToolTipText("チェックすると、このタグとレーティングの取得済み記録を消して最初から取得します");
        destination.setFont(Theme.font(Font.PLAIN, 12));
        destination.setForeground(Theme.MUTED);

        body.add(label("タグ"), "");
        body.add(tag, "wrap");
        body.add(label("レーティング"), "");
        body.add(rating, "wrap");
        body.add(label("取得枚数"), "");
        body.add(count, "wrap");
        body.add(label("進捗リセット"), "");
        body.add(resetProgress, "wrap");
        body.add(label("保存先"), "");
        body.add(destination, "wrap");
        updateDestination();
        return body;
    }

    private static JLabel label(String text) {
        JLabel label = new ARXLabel(text);
        label.setFont(Theme.font(Font.PLAIN, 13));
        label.setForeground(Theme.MUTED);
        return label;
    }

    private void updateDestination() {
        String value = tag.getText().trim();
        destination.setText(root.resolve("danbooru").resolve(DanbooruImporter.safeTag(value)).toString());
    }

    private Request request() {
        String value = tag.getText().trim();
        if (value.isEmpty()) {
            tag.requestFocusInWindow();
            return null;
        }
        int wanted = count.getSelectedItem() instanceof Integer number ? number : 30;
        return new Request(value, rating.getSelectedItem() instanceof DanbooruImporter.Rating chosen
                ? chosen : DanbooruImporter.Rating.NONE, wanted, resetProgress.isSelected());
    }

    /** Shows the dialog and passes the chosen request to {@code onConfirm}. */
    public static void show(Component parent, Path root, String initialTag, Consumer<Request> onConfirm) {
        if (parent == null) {
            throw new IllegalArgumentException("An owner component is required");
        }
        DanbooruDialog form = new DanbooruDialog(root, initialTag);
        new ARXDialog(parent, form.content())
                .title("Danbooru から画像を取得")
                .confirmIf("取得する", Icons.image(14, Theme.MUTED), () -> {
                    Request request = form.request();
                    if (request == null) {
                        return false;
                    }
                    onConfirm.accept(request);
                    return true;
                })
                .show();
    }
}
