/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.terminal.ui;

import java.awt.Dimension;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

import javax.swing.JDialog;
import javax.swing.WindowConstants;

/** A single native terminal in its own modeless window. */
public final class TerminalWindow extends JDialog {

    private final TerminalSurface surface;

    public TerminalWindow(Window owner, Path directory) {
        super(owner, "ターミナル — " + directory, ModalityType.MODELESS);
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(560, 320));
        setSize(900, 580);
        setLocationRelativeTo(owner);
        surface = new TerminalSurface(directory);
        setContentPane(surface);
        addWindowListener(new WindowAdapter() {
            @Override public void windowOpened(WindowEvent event) {
                surface.focusTerminal();
            }

            @Override public void windowClosing(WindowEvent event) {
                surface.close();
            }

            @Override public void windowClosed(WindowEvent event) {
                surface.close();
            }
        });
    }

    /** Called before the main frame is disposed; never waits on the EDT. */
    public void closeForApplicationExit() {
        surface.close();
        dispose();
    }

    public CompletableFuture<Void> termination() {
        return surface.termination();
    }
}
