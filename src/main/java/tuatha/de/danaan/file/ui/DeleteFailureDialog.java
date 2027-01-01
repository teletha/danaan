/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.file.ui;

import java.awt.Component;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.HierarchyEvent;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileSystemException;
import java.nio.file.Path;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

import kiss.I;
import laevatain.component.ARXButton;
import laevatain.component.ARXCheckBox;
import laevatain.component.ARXDialog;
import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXLabel;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXTextArea;
import laevatain.component.ARXWrapLabel;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import tuatha.de.danaan.file.FileOperations.DeleteAction;
import tuatha.de.danaan.file.FileOperations.DeleteDecision;
import tuatha.de.danaan.util.Translations;

/** Prompts on the EDT while the delete worker waits for the user's choice. */
final class DeleteFailureDialog {

    private static final DeleteDecision STOP = new DeleteDecision(DeleteAction.STOP, false);

    /** Keep prompts from concurrent delete jobs from covering one another. */
    private static final Semaphore PROMPT_SLOT = new Semaphore(1, true);

    private final ARXCheckBox remaining = new ARXCheckBox(I.translate("Apply this choice to other files"));

    private final ARXDialog dialog;

    private DeleteDecision decision = STOP;

    static DeleteDecision choose(Component parent, Path path, IOException failure) throws IOException {
        try {
            PROMPT_SLOT.acquire();
            CompletableFuture<DeleteDecision> result = new CompletableFuture<>();
            try {
                SwingUtilities.invokeLater(() -> open(parent, path, failure, result));
                return result.get();
            } finally {
                result.cancel(false);
                PROMPT_SLOT.release();
            }
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
            throw new CancellationException();
        } catch (ExecutionException error) {
            throw new IOException(error.getCause());
        }
    }

    private static void open(Component parent, Path path, IOException failure, CompletableFuture<DeleteDecision> result) {
        if (result.isDone()) {
            return;
        }
        JComponent root = SwingUtilities.getRootPane(parent);
        if (root == null || !root.isShowing()) {
            result.complete(STOP);
            return;
        }
        try {
            new DeleteFailureDialog(parent, path, failure, result);
        } catch (RuntimeException error) {
            result.completeExceptionally(error);
        }
    }

    private DeleteFailureDialog(Component parent, Path path, IOException failure, CompletableFuture<DeleteDecision> result) {
        ARXFlexPanel body = new ARXFlexPanel().vertical().gap(12);
        dialog = new ARXDialog(parent, body).title(Translations.text("Could not delete an entry")).size(520, -1);

        ARXWrapLabel cause = new ARXWrapLabel();
        cause.setSource(reason(failure));
        cause.setFont(Theme.font(Font.BOLD, 13));
        ARXFlexPanel summary = new ARXFlexPanel().gap(8)
                .add(new ARXLabel(Icons.of("mdi:alert-circle", 18, Theme.GOLD)), "aligny top")
                .add(cause, "growx, pushx, wmin 0");
        body.add(summary, "growx, wmin 0");

        ARXTextArea target = new ARXTextArea(2, 40).wrapWords();
        target.setText(path.toString());
        target.setEditable(false);
        target.setCaretPosition(0);
        target.setBackground(Theme.SIDEBAR);
        target.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        ARXScrollPane pathBox = new ARXScrollPane(target);
        pathBox.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        pathBox.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        ARXFlexPanel entry = new ARXFlexPanel().vertical().gap(4)
                .add(new ARXLabel(I.translate("Affected path")).color(Theme.MUTED))
                .add(pathBox, "growx, wmin 0");
        body.add(entry, "growx, wmin 0");

        ARXWrapLabel hint = new ARXWrapLabel();
        hint.setSource(Translations.text("Retrying may clear the read-only attribute."));
        hint.setForeground(Theme.MUTED);
        hint.setFont(Theme.font(Font.PLAIN, 12));
        body.add(hint, "growx, wmin 0");

        ARXButton stop = action("Stop deletion", ARXButton.Variant.SECONDARY, DeleteAction.STOP);
        ARXFlexPanel actions = new ARXFlexPanel().gap(8)
                .add(stop).spacer()
                .add(action("Skip this entry", ARXButton.Variant.SECONDARY, DeleteAction.SKIP))
                .add(action("Try deleting again", ARXButton.Variant.PRIMARY, DeleteAction.RETRY));
        ARXFlexPanel footer = new ARXFlexPanel().vertical().gap(10).padding(12, 0, 0, 0)
                .add(remaining).add(actions, "growx, wmin 0");
        footer.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER));
        body.add(footer, "growx, wmin 0");

        JComponent overlay = dialog.content();
        overlay.setFocusCycleRoot(true);
        overlay.addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && !overlay.isShowing()) {
                // Wait for the layer to finish removing itself before letting another prompt open.
                SwingUtilities.invokeLater(() -> {
                    dialog.closeImmediately();
                    result.complete(decision);
                });
            }
        });
        result.whenComplete((choice, error) -> {
            if (error != null) {
                SwingUtilities.invokeLater(dialog::closeImmediately);
            }
        });
        if (!result.isDone()) {
            dialog.show();
            SwingUtilities.invokeLater(() -> {
                if (dialog.isShowing()) {
                    dialog.relayout();
                    stop.requestFocusInWindow();
                }
            });
        }
    }

    private ARXButton action(String label, ARXButton.Variant variant, DeleteAction action) {
        ARXButton button = new ARXButton(I.translate(label), null, variant, () -> {
            if (dialog.isShowing()) {
                decision = new DeleteDecision(action, remaining.isSelected());
                dialog.close();
            }
        }).pill().focusable(true);
        button.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0, true), "choose");
        button.getActionMap().put("choose", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                button.doClick(0);
            }
        });
        return button;
    }

    private static String reason(IOException failure) {
        if (failure instanceof FileSystemException error) {
            if (error.getReason() != null) {
                return error.getReason();
            }
            if (error instanceof AccessDeniedException) {
                return Translations.text("Access denied");
            }
            if (error instanceof DirectoryNotEmptyException) {
                return Translations.text("The folder is not empty.");
            }
        }
        return failure.toString();
    }
}
