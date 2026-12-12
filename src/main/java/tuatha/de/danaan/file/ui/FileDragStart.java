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

import java.awt.event.InputEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.Predicate;

import javax.swing.JComponent;
import javax.swing.TransferHandler;

/**
 * Starts a file drag before the list or table can extend the selection with mouse motion. Swing's
 * built-in drag recognition lets the selection gesture run for a few motion events before its drag
 * threshold is crossed, so a quick drag can add neighbouring rows to the selection first. Consuming
 * that motion and starting the drag from the original press avoids the surprise.
 */
final class FileDragStart {

    /** Movement in pixels which turns a press into a drag. */
    private static final int THRESHOLD = 4;

    private final JComponent component;

    private final Predicate<MouseEvent> onItem;

    private MouseEvent press;

    private boolean dragging;

    FileDragStart(JComponent component, Predicate<MouseEvent> onItem) {
        this.component = component;
        this.onItem = onItem;
    }

    /**
     * Installs the press and release tracking. The component calls {@link #dragged} from its own
     * mouse-motion dispatch, before the UI's selection listeners can see the event.
     */
    void install() {
        component.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                // Shift-drag is a range selection gesture, not a file drag.
                press = event.getButton() == MouseEvent.BUTTON1 && !event.isShiftDown() && onItem.test(event)
                        ? event : null;
                dragging = false;
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                press = null;
                dragging = false;
            }
        });
    }

    /**
     * Returns true while the motion belongs to a drag, so the caller must not pass it to the
     * selection UI.
     */
    boolean dragged(MouseEvent event) {
        if (press == null) {
            return false;
        }
        if (dragging) {
            return true;
        }
        if ((event.getModifiersEx() & InputEvent.BUTTON1_DOWN_MASK) == 0) {
            press = null;
            return false;
        }
        if (Math.abs(event.getX() - press.getX()) < THRESHOLD
                && Math.abs(event.getY() - press.getY()) < THRESHOLD) {
            // Absorb the small movements which used to jitter the selection before the drag began.
            return true;
        }
        dragging = true;
        try {
            TransferHandler handler = component.getTransferHandler();
            if (handler != null) {
                // exportAsDrag accepts one action, not the source-action mask.
                int supported = handler.getSourceActions(component);
                int action = (press.getModifiersEx() & InputEvent.CTRL_DOWN_MASK) != 0
                        && (supported & TransferHandler.COPY) != 0 ? TransferHandler.COPY
                                : (supported & TransferHandler.MOVE) != 0 ? TransferHandler.MOVE
                                        : TransferHandler.COPY;
                handler.exportAsDrag(component, press, action);
            }
        } finally {
            dragging = false;
            press = null;
        }
        return true;
    }
}
