/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.component;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.util.function.Consumer;

import javax.swing.Icon;
import javax.swing.JTextField;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.Element;
import javax.swing.text.StyleConstants;

import com.formdev.flatlaf.FlatClientProperties;

import kiss.Variable;
import laevatain.ARXTextBinding;
import laevatain.api.ComponentHelper;
import laevatain.api.LiveTextHelper;
import laevatain.api.TextHelper;
import laevatain.preference.Theme;
import laevatain.util.InspectorSupport;

/**
 * A reusable search field with a leading icon, placeholder, clear button and a debounced text
 * callback. Fonts and colours come from the active FlatLaf theme.
 */
public final class ARXSearchField extends JTextField
        implements ComponentHelper<ARXSearchField>, TextHelper<ARXSearchField>, LiveTextHelper<ARXSearchField> {

    /** Default idle time before a text change is reported to the owner. */
    private static final int DEFAULT_DEBOUNCE_MS = 120;

    /** Breathing room around the leading icon, left and right. */
    private static final int ICON_PAD_LEFT = 4;

    private static final int ICON_PAD_RIGHT = 6;

    private final Timer debounce;

    private final ARXTextBinding placeholderBinding = new ARXTextBinding();

    private final ARXTextBinding textBinding = new ARXTextBinding();

    private Runnable onTextChanged = () -> {
    };

    /**
     * @param placeholder the hint shown while the field is empty
     * @param icon the leading icon, or null
     */
    public ARXSearchField(String placeholder, Icon icon) {
        this(placeholder, icon, DEFAULT_DEBOUNCE_MS);
        InspectorSupport.register(this);
    }

    /** @param placeholder a live hint which follows the interface language */
    public ARXSearchField(Variable<String> placeholder, Icon icon) {
        this(placeholder, icon, DEFAULT_DEBOUNCE_MS);
        InspectorSupport.register(this);
    }

    /** @param placeholder a live hint which follows the interface language */
    public ARXSearchField(Variable<String> placeholder, Icon icon, int debounceMillis) {
        this(ARXTextBinding.get(placeholder), icon, debounceMillis);
        setPlaceholder(placeholder);
        InspectorSupport.register(this);
    }

    public ARXSearchField(String placeholder, Icon icon, int debounceMillis) {
        super();
        putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, placeholder);
        // A search field should read as one at a glance even when the host passes no icon.
        putClientProperty(FlatClientProperties.TEXT_FIELD_LEADING_ICON, padded(icon != null ? icon : searchIcon()));
        putClientProperty(FlatClientProperties.TEXT_FIELD_SHOW_CLEAR_BUTTON, true);

        // Built in two steps: a listener passed inside the field's own initializer would be
        // reading debounce before it exists.
        debounce = new Timer(Math.max(0, debounceMillis), null);
        debounce.setRepeats(false);
        debounce.addActionListener(event -> {
            // Search on kana as soon as it appears, and on plain latin words such as "MID". Only
            // a mixed kana + romaji run (e.g. "ばｒ") is held back, because the trailing romaji is
            // still keystrokes rather than part of the term.
            if (hasMixedComposition()) {
                debounce.restart();
                return;
            }
            onTextChanged.run();
        });
        onDocumentChange(debounce::restart);
        // Swing beeps when Backspace/Delete has nothing to remove; the shared text helper owns that.
        suppressEmptyDeleteBeep();
        InspectorSupport.register(this);
    }

    /**
     * Uses the button height by default so the field lines up with the controls around it. An
     * explicit size set by the caller still wins.
     */
    @Override
    public Dimension getPreferredSize() {
        return Theme.withButtonHeight(super.getPreferredSize(), isPreferredSizeSet(), getFont());
    }

    @Override
    public Dimension getMinimumSize() {
        return Theme.withButtonHeight(super.getMinimumSize(), isMinimumSizeSet(), getFont());
    }

    /** A small magnifier tinted with the theme's muted text colour, used when no icon is supplied. */
    private static Icon searchIcon() {
        Color color = UIManager.getColor("TextField.placeholderForeground");
        if (color == null) {
            color = UIManager.getColor("Label.disabledForeground");
        }
        if (color == null) {
            color = new Color(0x808080);
        }
        final Color tint = color;
        return new Icon() {
            @Override
            public void paintIcon(Component component, Graphics graphics, int x, int y) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(tint);
                g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new Ellipse2D.Float(x + 1, y + 1, 9, 9));
                g.draw(new Line2D.Float(x + 9, y + 9, x + 13, y + 13));
                g.dispose();
            }

            @Override
            public int getIconWidth() {
                return 14;
            }

            @Override
            public int getIconHeight() {
                return 14;
            }
        };
    }

    /** Wraps an icon with transparent side padding so it does not touch the field edge or the text. */
    private static Icon padded(Icon icon) {
        return new Icon() {
            @Override
            public void paintIcon(Component component, Graphics graphics, int x, int y) {
                icon.paintIcon(component, graphics, x + ICON_PAD_LEFT, y);
            }

            @Override
            public int getIconWidth() {
                return ICON_PAD_LEFT + icon.getIconWidth() + ICON_PAD_RIGHT;
            }

            @Override
            public int getIconHeight() {
                return icon.getIconHeight();
            }
        };
    }

    /** Sets the callback invoked after the user stops typing. */
    public void onTextChanged(Runnable callback) {
        onTextChanged = callback == null ? () -> {
        } : callback;
    }

    /** Replaces the debounced callback with one that receives the trimmed query. Null removes it. */
    public ARXSearchField onQueryChanged(Consumer<? super String> callback) {
        onTextChanged(callback == null ? null : () -> callback.accept(query()));
        return this;
    }

    /** Replaces the hint, so the placeholder can follow the interface language. */
    public void setPlaceholder(String placeholder) {
        putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, placeholder);
        repaint();
    }

    /** Sets the current placeholder. */
    public ARXSearchField placeholder(String placeholder) {
        setPlaceholder(placeholder);
        return this;
    }

    /** Binds the hint to a live value; passing null clears it. */
    public void setPlaceholder(Variable<String> placeholder) {
        placeholderBinding.bindOrClear(placeholder, this::setPlaceholder);
    }

    /** Follows a live placeholder value. Null clears the placeholder and binding. */
    public ARXSearchField bindPlaceholder(Variable<String> placeholder) {
        setPlaceholder(placeholder);
        return this;
    }

    /** Binds the field contents to a live value; passing null clears the field. */
    @Override
    public void setText(Variable<String> text) {
        textBinding.bindOrClear(text, super::setText);
    }

    /** Returns the trimmed query text. */
    public String query() {
        return getText() == null ? "" : getText().trim();
    }

    /** Focuses the field and selects any text in it, the way a search shortcut expects. */
    public void reveal() {
        if (isShowing()) {
            requestFocusInWindow();
        }
        selectAll();
    }

    @Override
    public void removeNotify() {
        // The debounce timer holds this field until it fires; stop it when the field leaves the
        // hierarchy so a disposed pane is not kept alive for the reminder of the delay.
        debounce.stop();
        super.removeNotify();
    }

    /**
     * Whether a composing run is still just keystrokes: kana mixed with romaji ("ば$r") or a single
     * romaji character. Kana alone is a usable term and a latin word such as "MID" is a term in its
     * own right, so those search immediately. Reading the document rather than a flag keeps this
     * correct when the user cancels a conversion or clicks away.
     *
     * @return true while the in-flight text is not yet a usable search term
     */
    private boolean hasMixedComposition() {
        // A JTextField uses a PlainDocument, not a StyledDocument. PlainDocument still carries
        // per-character attributes, so checking the document type made the old test always false.
        if (!(getDocument() instanceof AbstractDocument document)) {
            return false;
        }
        return hasMixedComposition(document, document.getDefaultRootElement());
    }

    /** Walks every leaf, because a PlainDocument's runs are not always nested below paragraphs. */
    private static boolean hasMixedComposition(AbstractDocument document, Element element) {
        if (!element.isLeaf()) {
            for (int index = 0; index < element.getElementCount(); index++) {
                if (hasMixedComposition(document, element.getElement(index))) {
                    return true;
                }
            }
            return false;
        }
        AttributeSet attributes = element.getAttributes();
        if (attributes == null || attributes.getAttribute(StyleConstants.ComposedTextAttribute) == null) {
            return false;
        }
        try {
            String composing = document.getText(element.getStartOffset(), element.getEndOffset() - element.getStartOffset());
            boolean kana = false;
            boolean latin = false;
            for (int index = 0; index < composing.length(); index++) {
                kana |= isKana(composing.charAt(index));
                latin |= isLatin(composing.charAt(index));
            }
            // A lone romaji key is not a search term either, but a whole latin word such as "MID"
            // is. The mixed kana + romaji case is the usual half-converted input.
            return latin && (kana || composing.length() == 1);
        } catch (javax.swing.text.BadLocationException e) {
            // A concurrent edit removed the run; nothing to hold back.
            return false;
        }
    }

    private static boolean isLatin(char character) {
        // An IME shows unfinished romaji as fullwidth latin letters (ba-r, ba-k), so the ASCII
        // range alone misses exactly the keystrokes which must hold the search back.
        return character >= 'a' && character <= 'z' || character >= 'A' && character <= 'Z'
                || character >= 0xFF41 && character <= 0xFF5A || character >= 0xFF21 && character <= 0xFF3A;
    }

    private static boolean isKana(char character) {
        return character >= 0x3040 && character <= 0x30FF || character >= 0xFF66 && character <= 0xFF9D;
    }
}
