/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.file.ui;

import java.awt.Component;
import java.awt.Font;
import java.util.List;

import javax.swing.JPanel;

import laevatain.component.ARXButton;
import laevatain.component.ARXDialog;
import laevatain.component.ARXLabel;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.file.FileBrowser;

/**
 * Confirmation prompt for permanently deleting the selected entries.
 */
final class DeleteDialog {

    private DeleteDialog() {}

    static ARXDialog show(Component owner, List<FileBrowser.Entry> files, Runnable confirm) {
        var rows = files.stream()
                .map(entry -> new TargetFilesTable.Entry(entry.path(), entry.name(), entry.directory(), entry.size(),
                        entry.modified(), false))
                .toList();
        var table = new TargetFilesTable();
        table.setRows(rows);
        var content = new JPanel(new MigLayout("insets 2, fillx, wrap 1, gap 8", "[grow,fill]"));
        content.setOpaque(false);
        var heading = new JPanel(new MigLayout("insets 0, fillx, gap 10", "[grow,fill][]"));
        heading.setOpaque(false);
        heading.add(new ARXLabel("対象ファイル").font(Theme.font(Font.BOLD, 12)).color(Theme.TEXT));
        heading.add(new ARXLabel(files.size() + " 件を削除します。この操作は取り消せません。")
                .font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED));
        content.add(heading, "growx, wmin 0");
        content.add(table.component(), "growx, wmin 0");

        ARXDialog dialog = new ARXDialog(owner, content)
                .title("削除")
                .icon(Icons.of("mdi:trash-can", 18, Theme.DANGER))
                .topAligned()
                .gap(8)
                .size(560, -1)
                .focusConfirmation()
                .confirmVariant(ARXButton.Variant.DANGER)
                .confirm("削除", Icons.foreground("mdi:trash-can", 16), confirm);
        dialog.show();
        return dialog;
    }
}
