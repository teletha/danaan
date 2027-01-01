/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.opencode.ui;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import javax.imageio.ImageIO;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.TransferHandler;
import javax.swing.Action;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultEditorKit;

import laevatain.component.ARXButton;
import laevatain.component.ARXFileChooser;
import laevatain.component.ARXTextArea;
import laevatain.component.ARXToast;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.opencode.Attachment;

/** The prompt input with file attachments, drag-and-drop, clipboard images and stop control. */
final class Composer extends JPanel {

    interface Listener {
        void send(String text, List<Attachment> attachments);

        void stop();
    }

    private static final long MAX_FILE_BYTES = 20L * 1024 * 1024;

    private final Listener listener;

    private final ARXTextArea input = new ARXTextArea(2, 12).wrapWords();

    private final JPanel chips = new JPanel(new MigLayout("insets 0, gap 4, fillx, wrap 5, hideMode 3"));

    private final ARXButton attach;

    private final ARXButton send;

    private final ARXButton stop;

    private final List<Attachment> attachments = new ArrayList<>();

    /** Prompt texts accepted by the server, oldest first. */
    private final List<String> history = new ArrayList<>();

    private int historyIndex = -1;

    private String historyDraft = "";

    private boolean navigatingHistory;

    private boolean busy;

    private boolean sending;

    Composer(Listener listener) {
        super(new MigLayout("insets 9 14 3 14, gap 5, wrap 1, fillx, hideMode 3"));
        this.listener = listener;
        setOpaque(true);
        setBackground(Theme.BACKGROUND);
        setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER));

        chips.setOpaque(false);
        chips.setVisible(false);

        input.setFont(Theme.font(Font.PLAIN, 13));
        input.setForeground(Theme.TEXT);
        input.setBackground(Theme.SURFACE);
        input.setCaretColor(Theme.TEXT);
        input.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        input.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                changed();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                changed();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                changed();
            }

            private void changed() {
                if (!navigatingHistory) {
                    historyIndex = -1;
                    historyDraft = "";
                }
                adjustRows();
                updateButtons();
            }
        });

        JScrollPane inputScroll = new JScrollPane(input);
        inputScroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER, 1, true));
        inputScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        inputScroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        inputScroll.getViewport().setBackground(Theme.SURFACE);

        JPanel actions = new JPanel(new MigLayout("insets 0, gap 6, wrap 1, fillx, hideMode 3"));
        actions.setOpaque(false);
        attach = new ARXButton("添付", Icons.clipboard(14, Theme.MUTED), ARXButton.Variant.SECONDARY, this::chooseFiles);
        attach.setFont(Theme.font(Font.PLAIN, 12));
        attach.setToolTipText("ファイルを添付（ドラッグ＆ドロップ、画像は貼り付けも可）");
        stop = new ARXButton("停止", Icons.pause(14, Theme.DANGER), ARXButton.Variant.SECONDARY, listener::stop);
        stop.setFont(Theme.font(Font.PLAIN, 12));
        stop.setToolTipText("実行中のセッションを中断する");
        send = new ARXButton("送信", null, ARXButton.Variant.PRIMARY, this::submit);
        send.setFont(Theme.font(Font.BOLD, 12));
        send.setToolTipText("送信 (Enter)");
        actions.add(attach, "growx");
        actions.add(stop, "growx");
        actions.add(send, "growx");

        JPanel row = new JPanel(new MigLayout("insets 0, gap 8, fillx", "[grow,fill]6[]"));
        row.setOpaque(false);
        row.add(inputScroll, "growx, pushx, wmin 0");
        row.add(actions, "top");
        add(chips, "growx, hidemode 3");
        add(row, "growx");

        bindKeys();
        TransferHandler drop = new TransferHandler() {
            @Override
            public boolean canImport(TransferSupport support) {
                return support.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
            }

            @Override
            public boolean importData(TransferSupport support) {
                if (!canImport(support)) {
                    return false;
                }
                try {
                    Object data = support.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                    if (data instanceof List<?> files) {
                        List<Path> paths = new ArrayList<>();
                        for (Object item : files) {
                            if (item instanceof File file) {
                                paths.add(file.toPath());
                            }
                        }
                        addFiles(paths);
                        return !paths.isEmpty();
                    }
                } catch (Exception e) {
                    // The dropped data was not a file list after all.
                }
                return false;
            }
        };
        input.setTransferHandler(drop);
        setTransferHandler(drop);

        updateButtons();
    }

    private void bindKeys() {
        input.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "opencode-send");
        input.getActionMap().put("opencode-send", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                submit();
            }
        });
        input.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.SHIFT_DOWN_MASK),
                "opencode-newline");
        input.getActionMap().put("opencode-newline", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                input.replaceSelection("\n");
            }
        });

        javax.swing.Action defaultPaste = input.getActionMap().get(DefaultEditorKit.pasteAction);
        Object pasteKey = "opencode-paste";
        input.getActionMap().put(pasteKey, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                if (!pasteImage() && defaultPaste != null) {
                    defaultPaste.actionPerformed(event);
                }
            }
        });
        input.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_V,
                Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx()), pasteKey);

        Action defaultUp = input.getActionMap().get(DefaultEditorKit.upAction);
        input.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_UP, 0), "opencode-history-up");
        input.getActionMap().put("opencode-history-up", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                if (!history.isEmpty() && (historyIndex >= 0 || isCaretOnFirstLine())) {
                    if (historyIndex < 0) {
                        historyDraft = input.getText();
                        historyIndex = history.size() - 1;
                    } else if (historyIndex > 0) {
                        historyIndex--;
                    }
                    showHistory();
                } else if (defaultUp != null) {
                    defaultUp.actionPerformed(event);
                }
            }
        });
        Action defaultDown = input.getActionMap().get(DefaultEditorKit.downAction);
        input.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), "opencode-history-down");
        input.getActionMap().put("opencode-history-down", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                if (historyIndex >= 0) {
                    if (historyIndex < history.size() - 1) {
                        historyIndex++;
                    } else {
                        historyIndex = -1;
                    }
                    showHistory();
                } else if (defaultDown != null) {
                    defaultDown.actionPerformed(event);
                }
            }
        });
    }

    private boolean isCaretOnFirstLine() {
        try {
            return input.getLineOfOffset(input.getCaretPosition()) == 0;
        } catch (BadLocationException e) {
            return true;
        }
    }

    private void showHistory() {
        String value = historyIndex < 0 ? historyDraft : history.get(historyIndex);
        navigatingHistory = true;
        try {
            input.setText(value == null ? "" : value);
            input.setCaretPosition(input.getText().length());
        } finally {
            navigatingHistory = false;
        }
        adjustRows();
        updateButtons();
    }

    private void submit() {
        if (sending) {
            return;
        }
        String text = input.getText();
        if ((text == null || text.isBlank()) && attachments.isEmpty()) {
            return;
        }
        listener.send(text == null ? "" : text, List.copyOf(attachments));
    }

    private void chooseFiles() {
        ARXFileChooser chooser = new ARXFileChooser("opencodeAttach", null);
        chooser.setMultiSelectionEnabled(true);
        chooser.setDialogTitle("添付するファイルを選択");
        if (chooser.showOpenDialog(this) == ARXFileChooser.APPROVE_OPTION) {
            List<Path> paths = new ArrayList<>();
            for (File file : chooser.getSelectedFiles()) {
                paths.add(file.toPath());
            }
            addFiles(paths);
        }
    }

    /** Attaches local files, rejecting duplicates and files over the server's 20 MB limit. */
    void addFiles(List<Path> paths) {
        if (paths == null || paths.isEmpty()) {
            return;
        }
        boolean changed = false;
        for (Path path : paths) {
            if (path == null || !Files.isRegularFile(path)) {
                continue;
            }
            try {
                if (Files.size(path) > MAX_FILE_BYTES) {
                    toast("20MB を超えるファイルは添付できません: " + path.getFileName());
                    continue;
                }
            } catch (IOException e) {
                continue;
            }
            String uri = path.toAbsolutePath().toUri().toString();
            if (attachments.stream().anyMatch(item -> item.uri().equals(uri))) {
                continue;
            }
            attachments.add(new Attachment(path.getFileName().toString(), uri));
            changed = true;
        }
        if (changed) {
            renderChips();
            updateButtons();
        }
    }

    private boolean pasteImage() {
        try {
            Clipboard clipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
            if (!clipboard.isDataFlavorAvailable(DataFlavor.imageFlavor)) {
                return false;
            }
            Object data = clipboard.getData(DataFlavor.imageFlavor);
            if (!(data instanceof Image image) || image.getWidth(null) <= 0 || image.getHeight(null) <= 0) {
                return false;
            }
            BufferedImage buffered = new BufferedImage(image.getWidth(null), image.getHeight(null),
                    BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = buffered.createGraphics();
            try {
                graphics.drawImage(image, 0, 0, null);
            } finally {
                graphics.dispose();
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(buffered, "png", out);
            byte[] bytes = out.toByteArray();
            if (bytes.length > MAX_FILE_BYTES) {
                toast("20MB を超える画像は添付できません");
                return true;
            }
            String uri = "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes);
            if (attachments.stream().anyMatch(item -> item.uri().equals(uri))) {
                return true;
            }
            attachments.add(new Attachment("clipboard.png", uri));
            renderChips();
            updateButtons();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void renderChips() {
        chips.removeAll();
        for (Attachment attachment : attachments) {
            ARXButton chip = new ARXButton(attachment.name() + "  ×", null, ARXButton.Variant.SECONDARY,
                    () -> removeAttachment(attachment));
            chip.setFont(Theme.font(Font.PLAIN, 11));
            chip.setToolTipText("クリックで添付を削除: " + attachment.name());
            chips.add(chip);
        }
        chips.setVisible(!attachments.isEmpty());
        chips.revalidate();
        chips.repaint();
    }

    private void removeAttachment(Attachment attachment) {
        attachments.remove(attachment);
        renderChips();
        updateButtons();
    }

    private void adjustRows() {
        String text = input.getText();
        int lines = 1;
        for (int i = 0; text != null && i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                lines++;
            }
        }
        int rows = Math.max(2, Math.min(8, lines));
        if (input.getRows() != rows) {
            input.setRows(rows);
            revalidate();
        }
    }

    private boolean hasContent() {
        String text = input.getText();
        return !attachments.isEmpty() || (text != null && !text.isBlank());
    }

    private void updateButtons() {
        stop.setVisible(busy);
        stop.setEnabled(busy && !sending);
        send.setEnabled(!sending && hasContent());
        attach.setEnabled(!sending);
    }

    void setBusy(boolean busy) {
        this.busy = busy;
        updateButtons();
    }

    void setSending(boolean sending) {
        this.sending = sending;
        updateButtons();
    }

    /** Clears the prompt and its attachments after a successful send. */
    void clearInput() {
        String text = input.getText();
        if (text != null && !text.isBlank()) {
            if (history.isEmpty() || !history.get(history.size() - 1).equals(text)) {
                history.add(text);
                if (history.size() > 100) {
                    history.remove(0);
                }
            }
        }
        historyIndex = -1;
        historyDraft = "";
        navigatingHistory = true;
        try {
            input.setText("");
        } finally {
            navigatingHistory = false;
        }
        attachments.clear();
        renderChips();
        updateButtons();
    }

    void focusInput() {
        SwingUtilities.invokeLater(input::requestFocusInWindow);
    }

    private void toast(String message) {
        new ARXToast(this).show(ARXToast.Severity.WARNING, message);
    }
}
