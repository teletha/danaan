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
import java.awt.Font;
import java.util.List;
import java.util.function.BiConsumer;

import javax.swing.JPanel;

import laevatain.component.ARXButton;
import laevatain.component.ARXCheckBox;
import laevatain.component.ARXDialog;
import laevatain.component.ARXLabel;
import laevatain.component.ARXToggleButton;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.file.ui.TargetFilesTable;
import tuatha.de.danaan.media.Photo;
import tuatha.de.danaan.setting.LibrarySettings;
import tuatha.de.danaan.setting.LibrarySettings.DeleteMode;

/**
 * Confirmation prompt for removing photos from the library or deleting them from disk.
 * <p>
 * Built on the file manager's delete dialog: the same heading and target table, so both
 * confirmations look the same wherever the deletion starts. A segmented toggle switches between
 * dropping the catalog entries only and deleting the original files. The chosen mode is remembered
 * by {@link LibrarySettings}, so the next confirmation opens with it and deletions which skip the
 * prompt follow it too.
 * </p>
 */
public final class PhotoDeleteDialog {

    private PhotoDeleteDialog() {
    }

    /**
     * Opens the confirmation over the owning window.
     *
     * @param photos the photos about to be deleted
     * @param confirm run when the user confirms; receives the chosen mode and whether they asked not
     *            to be prompted again
     * @return the open dialog
     */
    public static ARXDialog show(Component owner, List<Photo> photos, BiConsumer<DeleteMode, Boolean> confirm) {
        // Archive entries are virtual: deleting their container would remove unrelated photos, so
        // the disk choice is not offered for them.
        boolean diskAllowed = photos.stream().noneMatch(Photo::archived);
        DeleteMode start = effectiveMode(photos);

        List<TargetFilesTable.Entry> rows = photos.stream()
                .map(photo -> new TargetFilesTable.Entry(photo.path(), photo.fileName(), false, photo.byteSize(), photo
                        .modifiedAt(), photo.archived()))
                .toList();
        TargetFilesTable table = new TargetFilesTable();
        table.setRows(rows);

        JPanel content = new JPanel(new MigLayout("insets 2, fillx, wrap 1, gap 8", "[grow,fill]"));
        content.setOpaque(false);

        ARXToggleButton<DeleteMode> modeToggle = new ARXToggleButton<>(DeleteMode.values());
        modeToggle.setFont(Theme.font(Font.PLAIN, 12));
        modeToggle.setSelectedItem(start);

        ARXLabel summary = new ARXLabel(summary(photos.size(), start)).font(Theme.font(Font.PLAIN, 11))
                .color(Theme.MUTED);
        JPanel heading = new JPanel(new MigLayout("insets 0, fillx, gap 10", "[grow,fill][]"));
        heading.setOpaque(false);
        heading.add(new ARXLabel("対象の写真").font(Theme.font(Font.BOLD, 12)).color(Theme.TEXT));
        heading.add(summary);
        content.add(heading, "growx, wmin 0");
        content.add(table.component(), "growx, wmin 0");

        // The options sit under the list, after the targets they apply to.
        if (diskAllowed) {
            content.add(modeToggle, "wmin 0, gaptop 2");
        }
        ARXCheckBox neverAsk = new ARXCheckBox("今後、削除時に問い合わせをしない").font(Theme.font(Font.PLAIN, 12));
        neverAsk.setOpaque(false);
        content.add(neverAsk, "growx, wmin 0");

        Runnable submit = () -> {
            DeleteMode chosen = modeToggle.getSelectedItem();
            // The choice also decides later deletions which skip the dialog entirely.
            if (diskAllowed) {
                LibrarySettings.deleteMode(chosen);
            }
            confirm.accept(chosen, neverAsk.isSelected());
        };

        ARXDialog dialog = new ARXDialog(owner, content)
                .title("写真を削除")
                .icon(Icons.of("mdi:trash-can", 18, Theme.DANGER))
                .topAligned()
                .gap(8)
                .size(560, -1)
                .focusConfirmation()
                .confirmVariant(ARXButton.Variant.DANGER)
                .confirm(actionLabel(start), Icons.foreground("mdi:trash-can", 16), submit);
        modeToggle.onSelected(mode -> {
            summary.setText(summary(photos.size(), mode));
            dialog.confirm(actionLabel(mode), Icons.foreground("mdi:trash-can", 16), submit);
        });
        dialog.show();
        return dialog;
    }

    /**
     * The mode a deletion uses now: the mode remembered from the last confirmation, and library
     * removal for archived photos, whose files cannot be deleted individually.
     */
    public static DeleteMode effectiveMode(List<Photo> photos) {
        if (photos.stream().anyMatch(Photo::archived)) {
            return DeleteMode.LIBRARY;
        }
        return LibrarySettings.deleteMode();
    }

    /** The sentence above the target table, kept in step with the chosen mode. */
    private static String summary(int count, DeleteMode mode) {
        return mode.deletesFromDisk() ? count + " 枚をディスクから完全に削除します。この操作は取り消せません。"
                : count + " 枚をライブラリから削除します。写真ファイル自体は削除されません。";
    }

    /** The confirm button caption for the chosen mode. */
    private static String actionLabel(DeleteMode mode) {
        return mode.deletesFromDisk() ? "ディスクから削除" : "ライブラリから削除";
    }
}
