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

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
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
import javax.swing.JButton;
import javax.swing.JComponent;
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
import laevatain.component.ARXLabel;
import laevatain.component.ARXTextArea;
import laevatain.component.ARXToast;
import com.formdev.flatlaf.util.UIScale;

import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.opencode.Attachment;

/** The prompt input with file attachments, drag-and-drop, clipboard images and stop control. */
final class Composer extends JPanel {

    interface Listener {
        void send(String text, List<Attachment> attachments);

        void stop();

        default void cycleAgent() {
        }

        default void openModelPicker() {
        }

        default void cycleVariant() {
        }
    }

    private static final long MAX_FILE_BYTES = 20L * 1024 * 1024;

    private final Listener listener;

    private final ARXTextArea input = new ARXTextArea(3, 12).wrapWords();

    private final JPanel chips = new JPanel(new MigLayout("insets 0, gap 4, fillx, wrap 5, hideMode 3"));

    private final AgentChip agent;

    private final ARXButton model;

    private final ARXButton variant;

    private final ARXButton attach;

    private final ARXButton send;

    private final ARXButton stop;

    private final ARXLabel hint;

    private final Surface surface;

    private JScrollPane inputScroll;

    private String placeholderText = "OpenCode にメッセージを送信…";

    private final List<Attachment> attachments = new ArrayList<>();

    /** Prompt texts accepted by the server, oldest first. */
    private final List<String> history = new ArrayList<>();

    private int historyIndex = -1;

    private String historyDraft = "";

    private boolean navigatingHistory;

    private boolean busy;

    private boolean sending;

    Composer(Listener listener) {
        super(new MigLayout("insets 11 16 11 16, gap 0, wrap 1, fillx, hideMode 3"));
        this.listener = listener;
        setOpaque(false);
        setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER));

        chips.setOpaque(false);
        chips.setVisible(false);

        input.setFont(Theme.font(Font.PLAIN, 13));
        input.setForeground(Theme.TEXT);
        input.setOpaque(false);
        input.setCaretColor(Theme.TEXT);
        input.setSelectionColor(Theme.ACCENT_SOFT);
        input.setSelectedTextColor(Theme.TEXT);
        input.setBorder(BorderFactory.createEmptyBorder(1, 1, 1, 1));
        input.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent event) {
                surface.setFocused(true);
            }

            @Override
            public void focusLost(FocusEvent event) {
                surface.setFocused(false);
            }
        });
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
                if (surface != null) {
                    surface.repaint();
                }
            }
        });

        inputScroll = new JScrollPane(input) {
            @Override
            public void paint(Graphics graphics) {
                super.paint(graphics);
                String text = input.getText();
                if (text != null && !text.isEmpty()) {
                    return;
                }
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                            RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
                    Point point = SwingUtilities.convertPoint(input, 0, 0, this);
                    FontMetrics metrics = g.getFontMetrics(input.getFont());
                    g.setFont(input.getFont());
                    g.setColor(Theme.MUTED);
                    int x = point.x + input.getInsets().left + 1;
                    int y = point.y + input.getInsets().top + metrics.getAscent() + 1;
                    g.drawString(placeholderText, x, y);
                } finally {
                    g.dispose();
                }
            }
        };
        inputScroll.setOpaque(false);
        inputScroll.setBorder(BorderFactory.createEmptyBorder());
        inputScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        inputScroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        inputScroll.getViewport().setOpaque(false);
        inputScroll.getViewport().setBackground(Theme.SURFACE);
        inputScroll.setMinimumSize(new Dimension(0, UIScale.scale(72)));

        surface = new Surface();
        agent = new AgentChip(listener::cycleAgent);
        agent.setEnabled(false);
        agent.setToolTipText("セッションを選択するとエージェントを切り替えられます");
        model = new ARXButton("モデル未選択", null, ARXButton.Variant.SECONDARY, listener::openModelPicker);
        model.setFont(Theme.font(Font.PLAIN, 11));
        model.arc(999);
        model.padding(3, 9);
        model.opaque(false);
        model.setEnabled(false);
        model.setToolTipText("セッションを選択するとモデルを切り替えられます");
        variant = new ARXButton("思考 既定", null, ARXButton.Variant.SECONDARY, listener::cycleVariant);
        variant.setFont(Theme.font(Font.PLAIN, 11));
        variant.arc(999);
        variant.padding(3, 9);
        variant.opaque(false);
        variant.setEnabled(false);
        variant.setToolTipText("セッションを選択すると思考レベルを切り替えられます");
        attach = new ARXButton("添付", Icons.clipboard(14, Theme.MUTED), ARXButton.Variant.SECONDARY,
                this::chooseFiles);
        attach.setFont(Theme.font(Font.PLAIN, 11));
        attach.arc(999);
        attach.padding(3, 9);
        attach.opaque(false);
        attach.setToolTipText("ファイルを添付（ドラッグ＆ドロップ、画像は貼り付けも可）");
        stop = new ARXButton("停止", Icons.pause(14, Theme.DANGER), ARXButton.Variant.SECONDARY, listener::stop);
        stop.setFont(Theme.font(Font.PLAIN, 11));
        stop.arc(999);
        stop.padding(3, 10);
        stop.opaque(false);
        stop.setToolTipText("実行中のセッションを中断する");
        send = new ARXButton("送信", Icons.foreground("mdi:send", 13), ARXButton.Variant.PRIMARY, this::submit);
        send.setFont(Theme.font(Font.BOLD, 11));
        send.arc(999);
        send.padding(3, 10);
        send.opaque(false);
        send.setToolTipText("送信 (Enter)");
        hint = new ARXLabel();
        hint.font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);

        JPanel toolbar = new JPanel(new MigLayout("insets 2 0 0 0, gap 8, fillx, hideMode 3"));
        toolbar.setOpaque(false);
        toolbar.add(agent, "shrinkx 0");
        toolbar.add(model, "shrinkx 0");
        toolbar.add(variant, "shrinkx 0");
        toolbar.add(attach, "shrinkx 0, gapleft 18");
        toolbar.add(hint, "growx, pushx, wmin 0");
        toolbar.add(stop, "shrinkx 0");
        toolbar.add(send, "shrinkx 0");

        surface.add(chips, "growx, hidemode 3");
        surface.add(inputScroll, "growx, pushx, wmin 0, hmin " + UIScale.scale(72));
        surface.add(toolbar, "growx");
        add(surface, "growx, wmin 0");

        bindKeys();
        // Keep the text component's own copy/cut/paste support while also accepting dropped files.
        input.getActionMap();
        TransferHandler textHandler = input.getTransferHandler();
        TransferHandler drop = new TransferHandler() {
            @Override
            public int getSourceActions(JComponent component) {
                return textHandler == null ? COPY : textHandler.getSourceActions(component) | COPY;
            }

            @Override
            public boolean canImport(TransferSupport support) {
                if (support.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                    return true;
                }
                return support.getComponent() == input && textHandler != null && textHandler.canImport(support);
            }

            @Override
            public boolean importData(TransferSupport support) {
                if (support.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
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
                return support.getComponent() == input && textHandler != null && textHandler.importData(support);
            }

            @Override
            public void exportToClipboard(JComponent component, Clipboard clipboard, int action)
                    throws IllegalStateException {
                if (textHandler != null) {
                    textHandler.exportToClipboard(component, clipboard, action);
                }
            }

            @Override
            public void exportAsDrag(JComponent component, InputEvent event, int action) {
                if (textHandler != null) {
                    textHandler.exportAsDrag(component, event, action);
                }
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
        input.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "opencode-stop");
        input.getActionMap().put("opencode-stop", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                if (busy && !sending) {
                    listener.stop();
                }
            }
        });
        input.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_TAB, InputEvent.SHIFT_DOWN_MASK),
                "opencode-cycle-agent");
        input.getActionMap().put("opencode-cycle-agent", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                listener.cycleAgent();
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
            ARXButton chip = new ARXButton(attachment.name() + "  ×", Icons.clipboard(12, Theme.MUTED),
                    ARXButton.Variant.SECONDARY, () -> removeAttachment(attachment));
            chip.setFont(Theme.font(Font.PLAIN, 11));
            chip.arc(999);
            chip.padding(2, 8);
            chip.opaque(false);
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
        int rows = Math.max(3, Math.min(10, lines));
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
        hint.setText(sending ? "送信しています…"
                : busy ? "応答中 · Enter 追加送信 / Shift+Enter 改行 / Esc 停止"
                        : "Enter 送信 / Shift+Enter 改行 · 画像は貼り付け・ドロップ");
        if (surface != null) {
            surface.revalidate();
            surface.repaint();
        }
    }

    void setBusy(boolean busy) {
        this.busy = busy;
        updateButtons();
    }

    /** Shows the active agent type next to the attach button with its identifying colour. */
    void setAgent(String agentId, String name, boolean enabled) {
        boolean hasAgent = agentId != null && !agentId.isBlank() && name != null && !name.isBlank();
        agent.setAgent(hasAgent ? agentId : null, hasAgent ? name : "エージェント未選択");
        agent.setEnabled(enabled && hasAgent);
        agent.setToolTipText(hasAgent ? enabled ? "エージェントを切り替え (Shift+Tab)"
                : "応答中はエージェントを切り替えできません" : "セッションを選択するとエージェントを切り替えられます");
    }

    /** Shows the active model next to the agent chip and opens the picker when clicked. */
    void setModel(String name, String tooltip, boolean enabled) {
        boolean hasModel = name != null && !name.isBlank();
        model.setText(hasModel ? name : "モデル未選択");
        model.setEnabled(enabled);
        model.setToolTipText(hasModel ? tooltip : enabled ? "モデルを選択" : "セッションを選択するとモデルを切り替えられます");
    }

    /** Shows the current reasoning level next to the model; clicking cycles the levels. */
    void setVariant(String label, String tooltip, boolean enabled) {
        variant.setText("思考 " + (label == null || label.isBlank() ? "既定" : label));
        variant.setEnabled(enabled);
        variant.setToolTipText(tooltip);
    }

    /** Replaces the placeholder shown inside the empty prompt input. */
    void setPlaceholder(String text) {
        placeholderText = text == null || text.isBlank() ? "OpenCode にメッセージを送信…" : text;
        if (inputScroll != null) {
            inputScroll.repaint();
        }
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

    /** Restores a prompt when sending failed after the composer was cleared optimistically. */
    void restoreInput(String text, List<Attachment> attachments) {
        historyIndex = -1;
        historyDraft = "";
        navigatingHistory = true;
        try {
            input.setText(text == null ? "" : text);
            input.setCaretPosition(input.getText().length());
        } finally {
            navigatingHistory = false;
        }
        this.attachments.clear();
        if (attachments != null) {
            for (Attachment attachment : attachments) {
                if (attachment != null && this.attachments.stream().noneMatch(item -> item.uri().equals(attachment.uri()))) {
                    this.attachments.add(attachment);
                }
            }
        }
        renderChips();
        adjustRows();
        updateButtons();
        focusInput();
    }

    void focusInput() {
        SwingUtilities.invokeLater(input::requestFocusInWindow);
    }

    private void toast(String message) {
        new ARXToast(this).show(ARXToast.Severity.WARNING, message);
    }

    /** Small pill showing the current agent in its agent-specific colour. */
    private static final class AgentChip extends JButton {

        private String agentId;

        private boolean hovered;

        AgentChip(Runnable action) {
            super("エージェント未選択");
            setFont(Theme.font(Font.PLAIN, 11));
            setBorder(BorderFactory.createEmptyBorder(3, 9, 3, 9));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addActionListener(event -> action.run());
            getModel().addChangeListener(event -> {
                boolean rolled = getModel().isRollover();
                if (rolled != hovered) {
                    hovered = rolled;
                    repaint();
                }
            });
        }

        void setAgent(String agentId, String name) {
            this.agentId = agentId;
            setText(name);
            revalidate();
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            int width = getWidth();
            int height = getHeight();
            if (width <= 0 || height <= 0) {
                return;
            }
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                        RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                boolean hasAgent = agentId != null;
                Color background = hasAgent
                        ? hovered && isEnabled() ? AgentColors.hover(agentId) : AgentColors.background(agentId)
                        : Theme.mix(Theme.SURFACE, Theme.TEXT, 0.04);
                Color foreground = hasAgent
                        ? isEnabled() ? AgentColors.foreground(agentId) : Theme.mix(AgentColors.foreground(agentId), Theme.MUTED, 0.4)
                        : Theme.MUTED;
                Color border = hasAgent ? AgentColors.border(agentId) : Theme.BORDER;
                g.setColor(background);
                g.fillRoundRect(0, 0, width, height, height, height);
                g.setColor(border);
                g.drawRoundRect(0, 0, width - 1, height - 1, height - 1, height - 1);
                g.setColor(foreground);
                g.setFont(getFont());
                FontMetrics metrics = g.getFontMetrics();
                String text = getText() == null ? "" : getText();
                int x = (width - metrics.stringWidth(text)) / 2;
                int y = (height - metrics.getHeight()) / 2 + metrics.getAscent();
                g.drawString(text, x, y);
            } finally {
                g.dispose();
            }
        }
    }

    /** The rounded composer card with a focus ring and a placeholder drawn behind the transparent input. */
    private final class Surface extends JPanel {

        private boolean focused;

        Surface() {
            super(new MigLayout("insets 10 12 9 12, gap 6, wrap 1, fillx, hideMode 3"));
            setOpaque(false);
        }

        void setFocused(boolean value) {
            if (focused != value) {
                focused = value;
                repaint();
            }
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            int width = getWidth();
            int height = getHeight();
            if (width <= 0 || height <= 0) {
                return;
            }
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color surface = Theme.SURFACE;
                g.setColor(new Color(surface.getRed(), surface.getGreen(), surface.getBlue(), 84));
                g.fillRoundRect(0, 0, width - 1, height - 1, 14, 14);
            } finally {
                g.dispose();
            }
        }
    }
}
