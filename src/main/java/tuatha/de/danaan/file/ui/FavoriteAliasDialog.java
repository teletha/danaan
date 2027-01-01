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
import java.nio.file.Path;
import java.util.function.Consumer;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import com.formdev.flatlaf.FlatClientProperties;

import kiss.I;
import laevatain.component.ARXDialog;
import laevatain.component.ARXLabel;
import laevatain.component.ARXTextField;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.util.Translations;

/** Styled editor for the word the launcher searches to open a favourite folder. */
final class FavoriteAliasDialog {

    private FavoriteAliasDialog() {
    }

    /**
     * Opens the alias editor over the owning window.
     *
     * @param owner the component whose window hosts the dialog
     * @param folder the favourite folder being edited
     * @param alias the current alias, possibly empty
     * @param onSave receives the entered text when the user saves; an empty text clears the alias
     */
    static void show(Component owner, Path folder, String alias, Consumer<String> onSave) {
        ARXTextField field = new ARXTextField(alias == null ? "" : alias, 24);
        field.setFont(Theme.font(Font.PLAIN, 13));
        field.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, Translations.text("e.g. work"));

        JPanel content = new JPanel(new MigLayout("insets 2, fillx, wrap 1, gap 8", "[grow,fill]"));
        content.setOpaque(false);
        ARXLabel destination = new ARXLabel(folder.toString()).font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);
        destination.putClientProperty("html.disable", Boolean.TRUE);
        destination.setToolTipText(folder.toString());
        content.add(destination, "growx, wmin 0");
        content.add(new ARXLabel(Translations.text("Launcher alias")).font(Theme.font(Font.BOLD, 12)).color(Theme.TEXT),
                "growx, wmin 0, gaptop 2");
        content.add(field, "growx, wmin 0, hmin 34");
        content.add(new ARXLabel(Translations.text("Type this in the launcher to find the folder. Leave it empty to remove the alias."))
                .font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED), "growx, wmin 0");

        ARXDialog dialog = new ARXDialog(owner, content)
                .title(Translations.text("Set alias"))
                .icon(Icons.of("mdi:tag", 18, Theme.ACCENT))
                .topAligned()
                .gap(8)
                .size(480, -1)
                .confirm(Translations.text("Save"), Icons.check(16, null), () -> onSave.accept(field.getText()));
        field.addActionListener(event -> dialog.acceptConfirmation());
        dialog.show();
        SwingUtilities.invokeLater(() -> {
            dialog.relayout();
            field.requestFocusInWindow();
            field.selectAll();
        });
    }
}
