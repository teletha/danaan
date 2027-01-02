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

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.ScrollPaneConstants;
import javax.swing.Timer;

import laevatain.component.ARXLabel;
import laevatain.component.ARXWrapLabel;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.opencode.ChatMessage;
import tuatha.de.danaan.opencode.ChatMessage.ReasoningBlock;
import tuatha.de.danaan.opencode.ChatMessage.TextBlock;
import tuatha.de.danaan.opencode.ChatMessage.ToolBlock;
import tuatha.de.danaan.terminal.ui.TerminalFonts;

/**
 * Draws one display entry in the OpenCode TUI style. A user or notice entry wraps one message; an
 * assistant entry groups every consecutive assistant message of a turn into one flat block: a
 * collapsible summary line for thoughts and tool calls, the flat Markdown answer, and a muted
 * metadata footer.
 */
final class MessageCard extends JPanel {

    /** The warm accent used by the OpenCode TUI for user bars, headings and agent names. */
    static final Color TUI_ACCENT = new Color(0xd0704f);

    private static final Set<String> KNOWN_CATEGORIES = Set.of("commands", "edits", "reads", "searches", "tools");

    /** User message bars keep their tint when the picture shows through behind the conversation. */
    private static final int USER_BACKGROUND_ALPHA = 84;

    private static final String[] SPINNER_FRAMES = { "⠋", "⠙", "⠹", "⠸", "⠼", "⠴", "⠦", "⠧", "⠇", "⠏" };

    private List<ChatMessage> messages;

    private final String kind;

    private final JPanel blocks = new JPanel(new MigLayout("insets 0, gap 4, wrap 1, fillx, hideMode 3"));

    private final List<BlockView> views = new ArrayList<>();

    private String signature = "";

    private ARXLabel waiting;

    private ARXWrapLabel error;

    private JPanel activityDetails;

    private ARXLabel activitySummary;

    private ARXLabel noticeSummary;

    private JPanel noticeDetails;

    private boolean noticeExpanded;

    private ARXLabel activitySpinner;

    private Timer activitySpinnerTimer;

    private int activitySpinnerFrame;

    private boolean activityExpanded;

    private JPanel footer;

    private ARXLabel footerAgent;

    private ARXLabel footerMeta;

    MessageCard(List<ChatMessage> messages) {
        super(new MigLayout("insets 0, gap 0, wrap 1, fillx, hideMode 3"));
        this.messages = messages == null || messages.isEmpty() ? List.of() : List.copyOf(messages);
        if (this.messages.isEmpty()) {
            kind = "";
            return;
        }
        ChatMessage first = this.messages.get(0);
        kind = first.type;
        switch (kind) {
        case "user" -> buildUser(first);
        case "assistant" -> buildAssistant();
        default -> buildNotice(first);
        }
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        if ("user".equals(kind)) {
            Color color = Theme.mix(Theme.BACKGROUND, Theme.TEXT, 0.045);
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), USER_BACKGROUND_ALPHA));
                g.fillRect(0, 0, getWidth(), getHeight());
            } finally {
                g.dispose();
            }
        }
        super.paintComponent(graphics);
    }

    private void buildUser(ChatMessage message) {
        setLayout(new MigLayout("insets 0, gap 3, wrap 1, fillx, hideMode 3"));
        setOpaque(false);
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 3, 0, 0, TUI_ACCENT),
                BorderFactory.createEmptyBorder(8, 12, 8, 12)));
        if (!message.text.isBlank()) {
            ARXWrapLabel text = new ARXWrapLabel().text(message.text).font(console(Font.PLAIN, 13))
                    .color(Theme.TEXT);
            add(text, "growx, wmin 0");
        }
        if (!message.attachments.isEmpty()) {
            JPanel files = new JPanel(new MigLayout("insets 0, gap 6, fillx, wrap 4, hideMode 3"));
            files.setOpaque(false);
            for (String name : message.attachments) {
                ARXLabel chip = new ARXLabel(name, Icons.clipboard(12, Theme.MUTED), javax.swing.SwingConstants.LEADING);
                chip.font(console(Font.PLAIN, 11)).color(Theme.MUTED);
                files.add(chip);
            }
            add(files, "growx, wmin 0");
        }
    }

    private void buildAssistant() {
        setLayout(new MigLayout("insets 4 0 4 0, gap 4, wrap 1, fillx, hideMode 3"));
        setOpaque(false);
        blocks.setOpaque(false);
        add(blocks, "growx, wmin 0");

        waiting = new ARXLabel("応答を待っています…");
        waiting.font(console(Font.PLAIN, 12)).color(Theme.MUTED);
        add(waiting);

        error = new ARXWrapLabel().font(console(Font.PLAIN, 12)).color(Theme.DANGER);
        error.setOpaque(false);
        add(error, "growx, wmin 0");

        footer = new JPanel(new MigLayout("insets 3 0 0 0, gap 0"));
        footer.setOpaque(false);
        footerAgent = new ARXLabel();
        footerAgent.font(console(Font.PLAIN, 11)).color(TUI_ACCENT);
        footerMeta = new ARXLabel();
        footerMeta.font(console(Font.PLAIN, 11)).color(Theme.MUTED);
        footer.add(footerAgent);
        footer.add(footerMeta);
        add(footer);
        update();
    }

    private void buildNotice(ChatMessage message) {
        setLayout(new MigLayout("insets 2 2 2 2, gap 3, wrap 1, fillx, hideMode 3"));
        setOpaque(false);
        boolean shell = "shell".equals(message.type) || "shell".equals(message.backgroundKind);
        if (shell && message.shellCommand != null) {
            add(new ShellNoticeView(message), "growx, wmin 0");
            return;
        }
        String notice = message.noticeText();
        if (notice == null || notice.isBlank()) {
            notice = "(無題)";
        }
        if ("system".equals(message.type) && (notice.length() > 200 || notice.indexOf('\n') >= 0)) {
            buildCollapsibleNotice(notice);
            return;
        }
        ARXWrapLabel label = new ARXWrapLabel().text(notice)
                .font(shell ? new Font(TerminalFonts.font().getFamily(), Font.PLAIN, Theme.scale(12))
                        : console(Font.PLAIN, 12))
                .color("idle".equals(message.type) || "compaction".equals(message.type) && "failed".equals(message.outcome)
                        ? Theme.DANGER
                        : Theme.MUTED);
        label.setOpaque(false);
        add(label, "growx, wmin 0");
    }

    private void buildCollapsibleNotice(String notice) {
        noticeExpanded = false;
        noticeSummary = new ARXLabel();
        noticeSummary.font(console(Font.PLAIN, 12)).color(Theme.MUTED);
        noticeSummary.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        noticeSummary.setOpaque(false);

        noticeDetails = new JPanel(new MigLayout("insets 4 18 4 0, fillx", "[grow,fill]", "[]"));
        noticeDetails.setOpaque(false);
        ARXWrapLabel body = new ARXWrapLabel().text(notice).font(console(Font.PLAIN, 12)).color(Theme.MUTED);
        body.setOpaque(false);
        noticeDetails.add(body, "growx, wmin 0");
        noticeDetails.setVisible(false);

        MouseAdapter toggle = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                noticeExpanded = !noticeExpanded;
                applyNoticeExpansion();
            }

            @Override
            public void mouseEntered(MouseEvent event) {
                noticeSummary.color(Theme.TEXT);
            }

            @Override
            public void mouseExited(MouseEvent event) {
                noticeSummary.color(Theme.MUTED);
            }
        };
        noticeSummary.addMouseListener(toggle);
        add(noticeSummary, "growx, wmin 0");
        add(noticeDetails, "growx, wmin 0");
        applyNoticeExpansion();
    }

    private void applyNoticeExpansion() {
        if (noticeSummary == null || noticeDetails == null) {
            return;
        }
        noticeSummary.setText((noticeExpanded ? "▼ " : "▶ ") + "システムメッセージ: " + noticeTitle());
        noticeDetails.setVisible(noticeExpanded);
        revalidate();
        repaint();
    }

    private String noticeTitle() {
        if (messages.isEmpty()) {
            return "";
        }
        String notice = messages.get(0).noticeText();
        if (notice == null) {
            return "";
        }
        for (String line : notice.split("\\R")) {
            String trimmed = line.strip();
            if (trimmed.isEmpty() || trimmed.equals("System message from the application, not from the user:")) {
                continue;
            }
            if (trimmed.length() > 90) {
                trimmed = trimmed.substring(0, 90).stripTrailing() + "…";
            }
            return trimmed;
        }
        return "";
    }

    /** Whether this card currently draws the given single message instance. */
    boolean isFor(ChatMessage candidate) {
        return messages.size() == 1 && messages.get(0) == candidate;
    }

    /** Applies the current state of the backing single message to the card. */
    void update() {
        if (!"assistant".equals(kind)) {
            return;
        }
        update(messages);
    }

    /** Replaces the backing messages (an assistant turn) and refreshes the card in place. */
    void update(List<ChatMessage> next) {
        if (!"assistant".equals(kind)) {
            return;
        }
        if (next != null) {
            messages = List.copyOf(next);
        }
        String current = signature();
        if (!current.equals(signature)) {
            signature = current;
            rebuildBlocks();
        } else {
            for (BlockView view : views) {
                view.refresh();
            }
        }
        updateActivitySummary();
        updateFooter();
        if (error != null) {
            String failure = lastError();
            error.setText(failure == null ? "" : failure);
            error.setVisible(failure != null && !failure.isBlank());
        }
        if (waiting != null) {
            boolean anyBlock = false;
            for (ChatMessage message : messages) {
                if (!message.blocks.isEmpty()) {
                    anyBlock = true;
                    break;
                }
            }
            String failure = lastError();
            waiting.setVisible(!anyBlock && (failure == null || failure.isBlank()));
        }
    }

    private String lastError() {
        String failure = null;
        for (ChatMessage message : messages) {
            if (message.error != null && !message.error.isBlank()) {
                failure = message.error;
            }
        }
        return failure;
    }

    private String signature() {
        StringBuilder out = new StringBuilder();
        for (ChatMessage message : messages) {
            out.append(message.id).append('{');
            for (ChatMessage.Block block : message.blocks) {
                if (block instanceof TextBlock) {
                    out.append("t;");
                } else if (block instanceof ReasoningBlock) {
                    out.append("r;");
                } else if (block instanceof ToolBlock tool) {
                    out.append("o#").append(tool.id).append(';');
                }
            }
            out.append('}');
        }
        return out.toString();
    }

    private void rebuildBlocks() {
        blocks.removeAll();
        views.clear();
        stopSpinner();
        activityDetails = null;
        activitySummary = null;
        activitySpinner = null;
        activitySpinnerTimer = null;
        activityExpanded = false;

        List<BlockView> activityViews = new ArrayList<>();
        List<BlockView> textViews = new ArrayList<>();
        for (int mi = 0; mi < messages.size(); mi++) {
            ChatMessage message = messages.get(mi);
            for (int bi = 0; bi < message.blocks.size(); bi++) {
                ChatMessage.Block block = message.blocks.get(bi);
                if (block instanceof ReasoningBlock) {
                    activityViews.add(new ReasoningView(mi, bi));
                } else if (block instanceof ToolBlock tool) {
                    activityViews.add(new ToolView(mi, bi, tool));
                } else if (block instanceof TextBlock) {
                    textViews.add(new TextView(mi, bi));
                }
            }
        }

        if (!activityViews.isEmpty()) {
            JPanel summaryRow = new JPanel(new BorderLayout());
            summaryRow.setOpaque(false);
            summaryRow.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            JPanel summaryInline = new JPanel();
            summaryInline.setLayout(new BoxLayout(summaryInline, BoxLayout.X_AXIS));
            summaryInline.setOpaque(false);
            activitySpinner = new ARXLabel(SPINNER_FRAMES[0]);
            activitySpinner.font(spinnerFont()).color(Theme.MUTED);
            activitySpinner.setVisible(false);
            summaryInline.add(activitySpinner);
            summaryInline.add(Box.createHorizontalStrut(4));
            activitySummary = new ARXLabel();
            activitySummary.font(console(Font.PLAIN, 11)).color(Theme.MUTED);
            activitySummary.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            summaryInline.add(activitySummary);
            summaryRow.add(summaryInline, BorderLayout.WEST);
            MouseAdapter toggle = new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    activityExpanded = !activityExpanded;
                    applyActivityExpansion();
                }

                @Override
                public void mouseEntered(MouseEvent event) {
                    activitySummary.color(Theme.TEXT);
                }

                @Override
                public void mouseExited(MouseEvent event) {
                    activitySummary.color(Theme.MUTED);
                }
            };
            summaryRow.addMouseListener(toggle);
            activitySummary.addMouseListener(toggle);
            blocks.add(summaryRow, "growx, wmin 0");

            activityDetails = new JPanel(new MigLayout("insets 2 0 4 12, gap 5, wrap 1, fillx, hideMode 3"));
            activityDetails.setOpaque(false);
            for (BlockView view : activityViews) {
                views.add(view);
                view.refresh();
                activityDetails.add(view, "growx, wmin 0");
            }
            activityDetails.setVisible(false);
            blocks.add(activityDetails, "growx, wmin 0");
        }

        for (BlockView view : textViews) {
            views.add(view);
            view.refresh();
            blocks.add(view, "growx, wmin 0");
        }
        updateActivitySummary();
        blocks.revalidate();
        blocks.repaint();
    }

    private void applyActivityExpansion() {
        if (activityDetails == null) {
            return;
        }
        activityDetails.setVisible(activityExpanded);
        updateActivitySummary();
        blocks.revalidate();
        blocks.repaint();
        revalidate();
        repaint();
    }

    private void updateActivitySummary() {
        if (activitySummary == null) {
            return;
        }
        String counts = activityCounts();
        boolean running = isRunning();
        if (counts.isBlank()) {
            activitySummary.setText("");
            setSpinnerVisible(false);
            return;
        }
        setSpinnerVisible(running);
        activitySummary.setText((running ? "" : activityExpanded ? "− " : "+ ") + counts);
    }

    private boolean isRunning() {
        for (ChatMessage message : messages) {
            if (message.streaming) {
                return true;
            }
        }
        return false;
    }

    private void setSpinnerVisible(boolean visible) {
        if (activitySpinner == null) {
            return;
        }
        activitySpinner.setVisible(visible);
        if (!visible) {
            stopSpinner();
            return;
        }
        if (activitySpinnerTimer == null) {
            activitySpinnerTimer = new Timer(100, event -> {
                activitySpinnerFrame = (activitySpinnerFrame + 1) % SPINNER_FRAMES.length;
                if (activitySpinner != null) {
                    activitySpinner.setText(SPINNER_FRAMES[activitySpinnerFrame]);
                }
            });
        }
        if (!activitySpinnerTimer.isRunning()) {
            activitySpinnerTimer.start();
        }
    }

    private void stopSpinner() {
        if (activitySpinnerTimer != null) {
            activitySpinnerTimer.stop();
        }
    }

    @Override
    public void removeNotify() {
        stopSpinner();
        super.removeNotify();
    }

    @Override
    public void addNotify() {
        super.addNotify();
        if (activitySpinner != null && activitySpinner.isVisible()) {
            setSpinnerVisible(true);
        }
    }

    private String activityCounts() {
        int thoughts = 0;
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (ChatMessage message : messages) {
            for (ChatMessage.Block block : message.blocks) {
                if (block instanceof ReasoningBlock) {
                    thoughts++;
                } else if (block instanceof ToolBlock tool) {
                    String name = tool.name == null ? "" : tool.name;
                    String category = switch (name) {
                    case "shell", "bash", "command" -> "commands";
                    case "edit", "write", "patch", "multiedit", "apply_patch" -> "edits";
                    case "read", "view" -> "reads";
                    case "grep", "glob", "list", "find", "search", "websearch", "webfetch" -> "searches";
                    default -> name.isBlank() ? "tools" : name;
                    };
                    counts.merge(category, 1, Integer::sum);
                }
            }
        }
        List<String> parts = new ArrayList<>();
        addCount(parts, counts, "commands", "command");
        addCount(parts, counts, "edits", "edit");
        if (thoughts > 0) {
            parts.add(thoughts + " thought" + (thoughts == 1 ? "" : "s"));
        }
        addCount(parts, counts, "reads", "read");
        addCount(parts, counts, "searches", "search");
        addCount(parts, counts, "tools", "tool");
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (!KNOWN_CATEGORIES.contains(entry.getKey())) {
                int count = entry.getValue();
                parts.add(count + " " + entry.getKey() + (count == 1 ? "" : "s"));
            }
        }
        return String.join(", ", parts);
    }

    private static void addCount(List<String> parts, Map<String, Integer> counts, String category, String singular) {
        int count = counts.getOrDefault(category, 0);
        if (count > 0) {
            parts.add(count + " " + singular + (count == 1 ? "" : "s"));
        }
    }

    private void updateFooter() {
        if (footer == null) {
            return;
        }
        ChatMessage last = null;
        for (ChatMessage message : messages) {
            String agent = message.agent == null ? "" : message.agent;
            String model = message.model == null ? "" : message.model.label();
            if (!agent.isBlank() || !model.isBlank()) {
                last = message;
            }
        }
        if (last == null) {
            footer.setVisible(false);
            return;
        }
        footer.setVisible(true);
        String rawAgent = last.agent == null ? "" : last.agent;
        String agent = rawAgent;
        if (!agent.isEmpty()) {
            agent = Character.toUpperCase(agent.charAt(0)) + agent.substring(1);
        }
        String model = last.model == null ? "" : last.model.label();
        footerAgent.setText(agent);
        if (!rawAgent.isBlank()) {
            footerAgent.setForeground(AgentColors.foreground(rawAgent));
        }
        footerAgent.setVisible(!agent.isEmpty());
        StringBuilder rest = new StringBuilder();
        if (!model.isEmpty()) {
            if (!agent.isEmpty()) {
                rest.append(" · ");
            }
            rest.append(model);
        }
        long duration = last.created > 0 && last.completed > last.created ? last.completed - last.created : 0;
        if (duration > 0) {
            rest.append(" · ").append(formatDuration(duration));
            if (last.outputTokens > 0) {
                double rate = last.outputTokens * 1000.0 / duration;
                rest.append(" · ").append(String.format(Locale.ROOT, "%.1f tok/s", rate));
            }
        }
        footerMeta.setText(rest.toString());
        footerMeta.setVisible(rest.length() > 0);
    }

    private static String formatDuration(long millis) {
        if (millis < 60_000) {
            return String.format(Locale.ROOT, "%.1fs", millis / 1000.0);
        }
        long totalSeconds = Math.round(millis / 1000.0);
        long minutes = totalSeconds / 60;
        long seconds = totalSeconds % 60;
        if (minutes < 60) {
            return minutes + "m " + seconds + "s";
        }
        long hours = minutes / 60;
        minutes %= 60;
        return hours + "h " + minutes + "m";
    }

    /** One view bound to one block of one message in the assistant turn. */
    private abstract class BlockView extends JPanel {

        final int messageIndex;

        final int blockIndex;

        BlockView(int messageIndex, int blockIndex) {
            super(new MigLayout("insets 0, gap 3, wrap 1, fillx, hideMode 3"));
            this.messageIndex = messageIndex;
            this.blockIndex = blockIndex;
            setOpaque(false);
        }

        abstract void refresh();
    }

    private final class TextView extends BlockView {

        private final MarkdownView markdown = new MarkdownView();

        TextView(int messageIndex, int blockIndex) {
            super(messageIndex, blockIndex);
            add(markdown, "growx, wmin 0");
        }

        @Override
        void refresh() {
            if (messageIndex < messages.size() && blockIndex < messages.get(messageIndex).blocks.size()
                    && messages.get(messageIndex).blocks.get(blockIndex) instanceof TextBlock block) {
                markdown.setMarkdown(block.text);
            }
        }
    }

    private final class ReasoningView extends BlockView {

        private final MarkdownView body = new MarkdownView();

        ReasoningView(int messageIndex, int blockIndex) {
            super(messageIndex, blockIndex);
            add(body, "growx, wmin 0");
        }

        @Override
        void refresh() {
            if (messageIndex < messages.size() && blockIndex < messages.get(messageIndex).blocks.size()
                    && messages.get(messageIndex).blocks.get(blockIndex) instanceof ReasoningBlock block) {
                body.setMarkdown(block.text);
            }
        }
    }

    private final class ToolView extends BlockView {

        private ToolBlock tool;

        private final ARXLabel icon = new ARXLabel();

        private final ARXLabel name = new ARXLabel();

        private final ARXLabel status = new ARXLabel();

        private final ARXLabel toggle = new ARXLabel();

        private final JPanel detail = new JPanel(new MigLayout("insets 4 0 0 0, gap 3, wrap 1, fillx, hideMode 3"));

        private final JPanel inputSection = new JPanel(new MigLayout("insets 0, gap 3, wrap 1, fillx, hideMode 3"));

        private final JPanel outputSection = new JPanel(new MigLayout("insets 0, gap 3, wrap 1, fillx, hideMode 3"));

        private final JPanel errorSection = new JPanel(new MigLayout("insets 0, gap 3, wrap 1, fillx, hideMode 3"));

        private final JTextArea inputArea = new JTextArea();

        private final JTextArea outputArea = new JTextArea();

        private final JTextArea errorArea = new JTextArea();

        private boolean expanded;

        private boolean touched;

        ToolView(int messageIndex, int blockIndex, ToolBlock tool) {
            super(messageIndex, blockIndex);
            this.tool = tool;
            setLayout(new MigLayout("insets 2 0 2 0, gap 4, wrap 1, fillx, hideMode 3"));

            JPanel header = new JPanel(new MigLayout("insets 0, gap 6, fillx", "[]2[]4[grow,fill]4[]"));
            header.setOpaque(false);
            header.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            name.font(console(Font.PLAIN, 12)).color(Theme.TEXT);
            status.font(console(Font.PLAIN, 11)).color(Theme.MUTED);
            toggle.font(console(Font.PLAIN, 10)).color(Theme.MUTED);
            toggle.setText("▶ 詳細");
            header.add(icon);
            header.add(name);
            header.add(status, "growx");
            header.add(toggle);
            MouseAdapter click = new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    toggle();
                }
            };
            header.addMouseListener(click);
            icon.addMouseListener(click);
            name.addMouseListener(click);
            status.addMouseListener(click);
            toggle.addMouseListener(click);

            detail.setOpaque(false);
            configureSection(inputSection, "入力", inputArea, Theme.TEXT);
            configureSection(outputSection, "出力", outputArea, Theme.TEXT);
            configureSection(errorSection, "エラー", errorArea, Theme.DANGER);
            detail.add(inputSection, "growx, wmin 0");
            detail.add(outputSection, "growx, wmin 0");
            detail.add(errorSection, "growx, wmin 0");
            detail.setVisible(false);
            add(header, "growx");
            add(detail, "growx, wmin 0");
        }

        private void toggle() {
            touched = true;
            expanded = !expanded;
            applyExpansion();
        }

        private void applyExpansion() {
            boolean visible = expanded && hasSectionContent();
            boolean changed = detail.isVisible() != visible;
            detail.setVisible(visible);
            toggle.setText(expanded ? "▼ 詳細" : "▶ 詳細");
            if (changed) {
                detail.revalidate();
                detail.repaint();
                revalidate();
            }
        }

        private boolean hasSectionContent() {
            return inputSection.isVisible() || outputSection.isVisible() || errorSection.isVisible();
        }

        @Override
        void refresh() {
            if (messageIndex < messages.size() && blockIndex < messages.get(messageIndex).blocks.size()
                    && messages.get(messageIndex).blocks.get(blockIndex) instanceof ToolBlock current) {
                tool = current;
            }
            String text = toolName(tool);
            if (!text.equals(name.getText())) {
                name.setText(text);
            }
            String state = tool.status == null ? "" : tool.status;
            Color color;
            String label;
            javax.swing.Icon graphic;
            switch (state) {
            case "streaming" -> {
                color = Theme.ACCENT;
                label = "入力中…";
                graphic = Icons.clock(13, color);
            }
            case "running" -> {
                color = Theme.ACCENT;
                label = "question".equalsIgnoreCase(tool.name) ? "回答待ち…" : "実行中…";
                graphic = Icons.clock(13, color);
            }
            case "error" -> {
                color = Theme.DANGER;
                label = "失敗";
                graphic = Icons.of("mdi:alert-circle", 13, color);
            }
            default -> {
                color = Theme.MUTED;
                label = "完了";
                graphic = Icons.check(13, color);
            }
            }
            icon.setIcon(graphic);
            status.setText(label);
            status.color(color);
            boolean expansionChanged = false;
            if (!touched) {
                boolean desired = !"completed".equals(state);
                if (desired != expanded) {
                    expanded = desired;
                    expansionChanged = true;
                }
            }
            boolean sectionsChanged = updateSection(inputSection, inputArea,
                    "question".equalsIgnoreCase(tool.name) ? "" : tool.input)
                    | updateSection(outputSection, outputArea, tool.output)
                    | updateSection(errorSection, errorArea, tool.error);
            boolean visible = expanded && hasSectionContent();
            if (detail.isVisible() != visible) {
                detail.setVisible(visible);
                expansionChanged = true;
            }
            toggle.setText(expanded ? "▼ 詳細" : "▶ 詳細");
            if (sectionsChanged || expansionChanged) {
                detail.revalidate();
                detail.repaint();
                revalidate();
            }
        }

    }

    /** A shell or background shell result with a compact header and expandable command/output. */
    private static final class ShellNoticeView extends JPanel {

        private final JPanel detail = new JPanel(new MigLayout("insets 4 0 0 0, gap 3, wrap 1, fillx, hideMode 3"));

        private final ARXLabel toggle = new ARXLabel();

        private final JTextArea commandArea = new JTextArea();

        private final JTextArea outputArea = new JTextArea();

        private boolean expanded;

        ShellNoticeView(ChatMessage message) {
            super(new MigLayout("insets 2 0 2 0, gap 4, wrap 1, fillx, hideMode 3"));
            setOpaque(false);
            String command = message.shellCommand == null ? "" : message.shellCommand;
            String output = message.shellOutput == null ? "" : message.shellOutput;
            String state = message.shellState == null ? "" : message.shellState;
            boolean running = "running".equalsIgnoreCase(state) || "streaming".equalsIgnoreCase(state);
            boolean error = "error".equalsIgnoreCase(state) || "failed".equalsIgnoreCase(state);
            boolean cancelled = "cancelled".equalsIgnoreCase(state) || "canceled".equalsIgnoreCase(state);

            Color color;
            String label;
            javax.swing.Icon graphic;
            if (running) {
                color = Theme.ACCENT;
                label = "実行中…";
                graphic = Icons.clock(13, color);
            } else if (error) {
                color = Theme.DANGER;
                label = "失敗";
                graphic = Icons.of("mdi:alert-circle", 13, color);
            } else if (cancelled) {
                color = Theme.MUTED;
                label = "キャンセル";
                graphic = Icons.close(13, color);
            } else {
                color = Theme.MUTED;
                label = "完了";
                graphic = Icons.check(13, color);
            }

            ARXLabel icon = new ARXLabel();
            icon.setIcon(graphic);
            ARXLabel title = new ARXLabel(shellSummary(command));
            title.font(console(Font.PLAIN, 12)).color(Theme.TEXT);
            ARXLabel status = new ARXLabel(label);
            status.font(console(Font.PLAIN, 11)).color(color);
            toggle.font(console(Font.PLAIN, 10)).color(Theme.MUTED);
            toggle.setText("▶ 詳細");

            JPanel header = new JPanel(new MigLayout("insets 0, gap 6, fillx", "[]2[]4[grow,fill]4[]"));
            header.setOpaque(false);
            header.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            header.add(icon);
            header.add(title);
            header.add(status, "growx");
            header.add(toggle);
            MouseAdapter click = new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    toggle();
                }
            };
            header.addMouseListener(click);
            icon.addMouseListener(click);
            title.addMouseListener(click);
            status.addMouseListener(click);
            toggle.addMouseListener(click);

            detail.setOpaque(false);
            if (!command.isBlank()) {
                JPanel section = new JPanel(new MigLayout("insets 0, gap 3, wrap 1, fillx, hideMode 3"));
                configureSection(section, "コマンド", commandArea, Theme.TEXT);
                updateSection(section, commandArea, command);
                detail.add(section, "growx, wmin 0");
            }
            if (!output.isBlank()) {
                JPanel section = new JPanel(new MigLayout("insets 0, gap 3, wrap 1, fillx, hideMode 3"));
                configureSection(section, error ? "エラー" : "出力", outputArea, error ? Theme.DANGER : Theme.TEXT);
                updateSection(section, outputArea, output);
                detail.add(section, "growx, wmin 0");
            }
            detail.setVisible(false);
            add(header, "growx");
            add(detail, "growx, wmin 0");
        }

        private void toggle() {
            expanded = !expanded;
            detail.setVisible(expanded);
            toggle.setText(expanded ? "▼ 詳細" : "▶ 詳細");
            detail.revalidate();
            detail.repaint();
            revalidate();
            repaint();
        }

        private static String shellSummary(String command) {
            String first = "";
            boolean multiline = false;
            for (String line : command.split("\\R", -1)) {
                if (first.isEmpty()) {
                    if (!line.isBlank()) {
                        first = line.strip();
                    }
                } else if (!line.isBlank()) {
                    multiline = true;
                    break;
                }
            }
            if (first.isEmpty()) {
                return "$ shell";
            }
            String summary = "$ " + first;
            if (summary.length() > 80) {
                return summary.substring(0, 79) + "…";
            }
            return multiline ? summary + " …" : summary;
        }
    }

    private static void configureSection(JPanel section, String title, JTextArea area, Color color) {
        section.setOpaque(false);
        ARXLabel label = new ARXLabel(title);
        label.font(console(Font.BOLD, 10)).color(Theme.MUTED);
        section.add(label);
        area.setEditable(false);
        area.setFont(new Font(TerminalFonts.font().getFamily(), Font.PLAIN, Theme.scale(11)));
        area.setForeground(color);
        area.setBackground(Theme.SURFACE);
        area.setCaretColor(Theme.TEXT);
        area.setBorder(BorderFactory.createEmptyBorder(5, 6, 5, 6));
        area.setLineWrap(false);
        area.setRows(1);
        area.setColumns(32);
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER, 1, true));
        scroll.getViewport().setBackground(Theme.SURFACE);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        section.add(scroll, "growx, wmin 0");
    }

    private static boolean updateSection(JPanel section, JTextArea area, String text) {
        boolean present = text != null && !text.isBlank();
        String value = present ? text : "";
        boolean changed = false;
        if (!value.equals(area.getText())) {
            area.setText(value);
            changed = true;
        }
        int rows = Math.min(Math.max(value.isEmpty() ? 1 : value.split("\n", -1).length, 1), 12);
        if (area.getRows() != rows) {
            area.setRows(rows);
            changed = true;
        }
        if (section.isVisible() != present) {
            section.setVisible(present);
            changed = true;
        }
        return changed;
    }

    private static Font console(int style, int size) {
        return new Font(TerminalFonts.font().getFamily(), style, Theme.scale(size));
    }

    /** Braille glyphs are missing from some console fonts, so fall back to a font that has them. */
    private static Font spinnerFont() {
        int size = Theme.scale(13);
        Font primary = console(Font.PLAIN, 13);
        if (primary.canDisplay(0x280B)) {
            return primary;
        }

        for (String family : new String[] { "Cascadia Mono", "Cascadia Code", "DejaVu Sans Mono",
                "Segoe UI Symbol", Font.MONOSPACED }) {
            Font candidate = new Font(family, Font.PLAIN, size);
            if (candidate.canDisplay(0x280B)) {
                return candidate;
            }
        }
        return new Font(Font.MONOSPACED, Font.PLAIN, size);
    }

    private static String toolName(ToolBlock tool) {
        return tool.name == null || tool.name.isBlank() ? "ツール" : tool.name;
    }
}

