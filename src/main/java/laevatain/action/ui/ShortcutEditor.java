/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.action.ui;

import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Collections;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JSeparator;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;

import com.formdev.flatlaf.FlatClientProperties;

import kiss.Disposable;
import kiss.Variable;
import laevatain.ARXTextBinding;
import laevatain.action.ActionDefinition;
import laevatain.action.ActionPresentation;
import laevatain.action.ShortcutSettings;
import laevatain.action.ShortcutSettings.Conflict;
import laevatain.api.KeyBindingHelper;
import laevatain.component.ARXButton;
import laevatain.component.ARXLabel;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXTextField;
import laevatain.component.ARXWrapLabel;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import laevatain.util.Language;
import net.miginfocom.swing.MigLayout;

/** Edits a single action's assignment as a draft until Save is pressed. */
final class ShortcutEditor<A extends ActionDefinition> extends JDialog {

    private static final int IDLE = -2;

    private static final int ADD = -1;

    private static final int MODIFIERS = InputEvent.SHIFT_DOWN_MASK | InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK
            | InputEvent.META_DOWN_MASK | InputEvent.ALT_GRAPH_DOWN_MASK;

    private final Disposable translations = Disposable.empty();

    private final ShortcutSettings<A> shortcuts;

    private final A action;

    private final List<KeyStroke> original;

    private final DefaultListModel<KeyStroke> draft = new DefaultListModel<>();

    private final JList<KeyStroke> keys = new JList<>(draft);

    private final ARXTextField input = new ARXTextField();

    private final ARXWrapLabel message = new ARXWrapLabel();

    private final CardLayout keysLayout = new CardLayout();

    private final JPanel keysPanel = new JPanel(keysLayout);

    private final CardLayout toolsLayout = new CardLayout();

    private final JPanel tools = new JPanel(toolsLayout);

    private final ARXButton add = button("Add shortcut", Icons.plus(14, Theme.ACCENT), ARXButton.Variant.TINTED, () -> record(ADD));

    private final ARXButton change = button("Change", Icons.pencil(14, Theme.MUTED), ARXButton.Variant.SECONDARY, this::changeSelected);

    private final ARXButton remove = button("Remove", Icons.close(13, Theme.MUTED), ARXButton.Variant.SECONDARY, this::removeSelected);

    private final ARXButton restore = button("Restore defaults", null, ARXButton.Variant.SECONDARY, this::restoreDefaults);

    private final ARXButton save = button("Save", null, ARXButton.Variant.PRIMARY, this::save);

    private int recording = IDLE;

    private KeyStroke candidate;

    ShortcutEditor(Window owner, ShortcutSettings<A> shortcuts, A action) {
        super(owner, ModalityType.APPLICATION_MODAL);
        this.shortcuts = shortcuts;
        this.action = action;
        original = shortcuts.shortcuts(action);
        draft.addAll(original);
        translations.add(ARXTextBinding.onEDT(text("Edit shortcuts"), this::setTitle));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        JPanel body = new JPanel(new MigLayout("insets 20, gap 0 9, fill, wrap, hideMode 3", "[grow,fill]", "[][][grow,fill][][][][]"));
        body.setBackground(Theme.SURFACE);
        body.add(new ARXLabel(text(action.label())).font(Theme.font(Font.BOLD, 19)).color(Theme.TEXT));
        body.add(new ARXLabel(text(action.surface().label())).color(Theme.MUTED), "gaptop 0, gapbottom 5");
        body.add(buildKeys(), "grow, push");
        body.add(buildTools(), "growx");
        message.setForeground(Theme.DANGER);
        message.setVisible(false);
        body.add(message, "growx, wmin 0, hmax 72");
        body.add(new JSeparator(), "growx, gaptop 4");
        body.add(footer(), "growx, gaptop 4");
        setContentPane(body);
        getRootPane().setDefaultButton(save);
        KeyBindingHelper.bind(getRootPane(), JComponent.WHEN_IN_FOCUSED_WINDOW, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                () -> {
                    if (recording == IDLE) {
                        dispose();
                    } else {
                        stopRecording();
                        focusKeys();
                    }
                });
        if (!draft.isEmpty()) {
            keys.setSelectedIndex(0);
        }
        refresh();
        pack();
        setSize(Math.max(475, getWidth()), getHeight());
        setMinimumSize(getSize());
        setLocationRelativeTo(owner);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent event) {
                if (draft.isEmpty()) {
                    record(ADD);
                } else {
                    SwingUtilities.invokeLater(ShortcutEditor.this::focusKeys);
                }
            }
        });
    }

    @Override
    public void dispose() {
        translations.dispose();
        message.bindText(null);
        super.dispose();
    }

    private JPanel buildKeys() {
        keysPanel.setBackground(Theme.SURFACE);
        keysPanel.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        keys.setBackground(Theme.SURFACE);
        keys.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        keys.setVisibleRowCount(Math.clamp(original.size(), 2, 4));
        keys.setFixedCellHeight(Theme.buttonHeight(keys.getFont()) + 6);
        keys.getAccessibleContext().setAccessibleName(text("Assigned shortcuts").get());
        ShortcutKeyCaps caps = new ShortcutKeyCaps();
        keys.setCellRenderer((list, key, index, selected, focused) -> {
            caps.setFont(list.getFont());
            caps.display(List.of(ActionPresentation.keyText(key)), "", selected ? Theme.ACCENT_SOFT : Theme.SURFACE);
            return caps;
        });
        keys.addListSelectionListener(event -> refresh());
        keys.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                int index = keys.locationToIndex(event.getPoint());
                Rectangle cell = index < 0 ? null : keys.getCellBounds(index, index);
                if (event.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(event) && cell != null && cell.contains(event.getPoint())) {
                    changeSelected();
                }
            }
        });
        KeyBindingHelper.bind(keys, JComponent.WHEN_FOCUSED, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), this::changeSelected);
        JPanel empty = new JPanel(new MigLayout("fill, insets 10"));
        empty.setOpaque(false);
        empty.add(new ARXLabel(text("No shortcut assigned")).color(Theme.MUTED), "push, center");
        keysPanel.add(new ARXScrollPane(keys).background(Theme.SURFACE), "keys");
        keysPanel.add(empty, "empty");
        return keysPanel;
    }

    private JPanel buildTools() {
        tools.setOpaque(false);
        JPanel actions = new JPanel(new MigLayout("insets 0, gap 7"));
        actions.setOpaque(false);
        actions.add(add);
        actions.add(change);
        actions.add(remove);
        tools.add(actions, "actions");

        JPanel recorder = new JPanel(new MigLayout("insets 0, fillx, gap 7", "[grow,fill][]"));
        recorder.setOpaque(false);
        input.setEditable(false);
        input.enableInputMethods(false);
        Variable<String> prompt = text("Press a key combination");
        translations.add(ARXTextBinding.onEDT(prompt, value -> {
            input.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, value);
            input.getAccessibleContext().setAccessibleName(value);
        }));
        input.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent event) {
                if (recording == IDLE) {
                    return;
                }
                event.consume();
                switch (event.getKeyCode()) {
                case KeyEvent.VK_UNDEFINED, KeyEvent.VK_CONTROL, KeyEvent.VK_SHIFT, KeyEvent.VK_ALT, KeyEvent.VK_META, KeyEvent.VK_ALT_GRAPH -> {
                }
                default -> preview(KeyStroke.getKeyStroke(event.getKeyCode(), event.getModifiersEx() & MODIFIERS));
                }
            }

            @Override
            public void keyReleased(KeyEvent event) {
                if (recording != IDLE) {
                    event.consume();
                    if (candidate != null && candidate.getKeyCode() == event.getKeyCode()) {
                        accept(candidate);
                    }
                }
            }
        });
        recorder.add(input, "growx");
        recorder.add(button("Stop recording", null, ARXButton.Variant.SECONDARY, () -> {
            stopRecording();
            focusKeys();
        }));
        tools.add(recorder, "record");
        return tools;
    }

    private JPanel footer() {
        JPanel footer = new JPanel(new MigLayout("insets 0, fillx, gap 8", "[grow][][]"));
        footer.setOpaque(false);
        footer.add(restore, "left");
        footer.add(button("Cancel", null, ARXButton.Variant.SECONDARY, this::dispose));
        footer.add(save, "wmin 72");
        return footer;
    }

    private void changeSelected() {
        if (recording == IDLE && keys.getSelectedIndex() >= 0) {
            record(keys.getSelectedIndex());
        }
    }

    private void record(int index) {
        recording = index;
        setMessage(null);
        input.setText("");
        toolsLayout.show(tools, "record");
        refresh();
        SwingUtilities.invokeLater(input::requestFocusInWindow);
    }

    private void preview(KeyStroke key) {
        if (key.equals(candidate)) {
            return;
        }
        candidate = null;
        input.setText(ActionPresentation.keyText(key));
        int index = draft.indexOf(key);
        if (index >= 0 && index != recording) {
            setMessage(text("This shortcut is already assigned to this action."));
            return;
        }
        Conflict<A> conflict = shortcuts.conflict(action, List.of(key));
        if (conflict != null) {
            showConflict(conflict);
            return;
        }
        setMessage(null);
        candidate = key;
    }

    private void accept(KeyStroke key) {
        int edited = recording == ADD ? draft.size() : recording;
        if (recording == ADD) {
            draft.addElement(key);
        } else {
            draft.set(recording, key);
        }
        keys.setSelectedIndex(edited);
        keys.ensureIndexIsVisible(edited);
        stopRecording();
        focusKeys();
    }

    private void stopRecording() {
        recording = IDLE;
        candidate = null;
        toolsLayout.show(tools, "actions");
        setMessage(null);
        refresh();
    }

    private void removeSelected() {
        int index = keys.getSelectedIndex();
        if (index >= 0) {
            draft.remove(index);
            keys.setSelectedIndex(Math.min(index, draft.size() - 1));
            setMessage(null);
            refresh();
            focusKeys();
        }
    }

    private void restoreDefaults() {
        List<KeyStroke> defaults = action.defaultShortcuts();
        Conflict<A> conflict = shortcuts.conflict(action, defaults);
        if (conflict != null) {
            showConflict(conflict);
            return;
        }
        draft.clear();
        draft.addAll(defaults);
        keys.setSelectedIndex(draft.isEmpty() ? -1 : 0);
        setMessage(null);
        refresh();
        focusKeys();
    }

    private void save() {
        Conflict<A> conflict = shortcuts.setShortcuts(action, Collections.list(draft.elements()));
        if (conflict == null) {
            dispose();
        } else {
            showConflict(conflict);
        }
    }

    private void showConflict(Conflict<A> conflict) {
        setMessage(text("{0} is already assigned to {1} ({2}).", ActionPresentation.keyText(conflict.shortcut()),
                text(conflict.action().label()).get(), text(conflict.action().surface().label()).get()));
    }

    private void setMessage(Variable<String> value) {
        if (value != null && tools.getWidth() > 0) {
            // Measure the first wrapped message at the actual dialog width.
            message.setSize(tools.getWidth(), 1);
        }
        message.bindText(value).visible(value != null);
        input.putClientProperty(FlatClientProperties.OUTLINE, value != null && recording != IDLE ? "error" : null);
    }

    private void focusKeys() {
        (draft.isEmpty() ? add : keys).requestFocusInWindow();
    }

    private void refresh() {
        keysLayout.show(keysPanel, draft.isEmpty() ? "empty" : "keys");
        boolean idle = recording == IDLE;
        boolean selected = keys.getSelectedIndex() >= 0;
        change.setEnabled(idle && selected);
        remove.setEnabled(idle && selected);
        List<KeyStroke> current = Collections.list(draft.elements());
        restore.setEnabled(idle && !current.equals(action.defaultShortcuts()));
        save.setEnabled(idle && !current.equals(original));
    }

    private Variable<String> text(String source, Object... args) {
        return Language.translate(translations, source, args);
    }

    private ARXButton button(String title, Icon icon, ARXButton.Variant variant, Runnable run) {
        return new ARXButton(text(title), icon, variant, run).focusable(true);
    }
}
