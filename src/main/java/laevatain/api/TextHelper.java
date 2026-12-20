/*
 * Copyright (C) 2026 Nameless Production Committee
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          http://opensource.org/licenses/mit-license.php
 */
package laevatain.api;

import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.util.Objects;
import javax.swing.JTextArea;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.Caret;
import javax.swing.text.JTextComponent;

/**
 * Fluent helpers for text components: editing, the caret and the wrapping flags of a text area. The
 * text-area-only settings check the component type and are no-ops on a plain text field, so every
 * {@link JTextComponent} can share this interface.
 *
 * @param <C> the concrete text component type returned by every helper, so chains keep the caller's type
 */
public interface TextHelper<C extends JTextComponent> {
    /** Sets the current text. Use {@link LiveTextHelper#bindText} to change a live binding. */
    default C text(String text) {
        ((JTextComponent) this).setText(text);
        return self();
    }

    /** Runs a callback for edits to the current document, including programmatic edits, without debouncing. */
    default C onDocumentChange(Runnable callback) {
        Objects.requireNonNull(callback);
        ((JTextComponent) this).getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                callback.run();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                callback.run();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                callback.run();
            }
        });
        return self();
    }

    /**
     * <p>
     * Stops Swing from beeping when Backspace or Delete is pressed with nothing to remove. The empty
     * field is the familiar case, but a caret sitting at the start of a non-empty field would beep too;
     * a selection is always deletable and is left alone.
     * </p>
     * <p>
     * Installed once in a text component's constructor so the behaviour is inherited by every ARX
     * field, rather than re-added wherever a field appears.
     * </p>
     *
     * @return this component
     */
    default C suppressEmptyDeleteBeep() {
        ((JTextComponent) this).addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent event) {
                if (consumes((JTextComponent) event.getSource(), event.getKeyCode())) {
                    event.consume();
                }
            }
        });

        return self();
    }

    /** Whether a key would delete nothing and should therefore never reach Swing's beep. */
    static boolean consumes(JTextComponent text, int key) {
        if (key != KeyEvent.VK_BACK_SPACE && key != KeyEvent.VK_DELETE) {
            return false;
        }
        int start = text.getSelectionStart();
        if (start != text.getSelectionEnd()) {
            return false;
        }

        return key == KeyEvent.VK_BACK_SPACE ? start == 0 : start >= text.getDocument().getLength();
    }

    /**
     * Sets whether the text can be edited. Read-only labels and viewers turn this off.
     *
     * @param editable true to allow editing
     * @return this component
     */
    default C editable(boolean editable) {
        ((JTextComponent) this).setEditable(editable);
        return self();
    }

    /**
     * Replaces the caret. A read-only component can install a caret which never scrolls the viewport.
     *
     * @param caret the caret to install, or null for none
     * @return this component
     */
    default C caret(Caret caret) {
        ((JTextComponent) this).setCaret(caret);
        return self();
    }

    /**
     * Enables word wrapping, but only on a {@link JTextArea}; other text components ignore it.
     *
     * @param wrap true to wrap lines
     * @return this component
     */
    default C lineWrap(boolean wrap) {
        if (this instanceof JTextArea area) {
            area.setLineWrap(wrap);
        }
        return self();
    }

    /**
     * Wraps at word boundaries instead of mid-word, but only on a {@link JTextArea}.
     *
     * @param wrap true to wrap at words
     * @return this component
     */
    default C wrapStyleWord(boolean wrap) {
        if (this instanceof JTextArea area) {
            area.setWrapStyleWord(wrap);
        }
        return self();
    }

    @SuppressWarnings("unchecked")
    private C self() {
        return (C) this;
    }
}
