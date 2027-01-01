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

import java.awt.Dimension;
import java.awt.Font;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JViewport;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import laevatain.component.ARXButton;
import laevatain.component.ARXLabel;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXWrapLabel;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.opencode.ChatMessage;
import tuatha.de.danaan.opencode.ConversationModel;
import tuatha.de.danaan.opencode.FormRequest;
import tuatha.de.danaan.opencode.PermissionRequest;

/** The scrollable conversation of the open session, including permission and question cards. */
final class ConversationView extends JPanel {

    interface Listener {
        void replyPermission(PermissionRequest request, String decision);

        default void replyForm(FormRequest request, java.util.Map<String, Object> answer) {
        }

        default void cancelForm(FormRequest request) {
        }
    }

    private static final int UPDATE_DELAY = 60;

    private final ConversationModel model;

    private final Listener listener;

    private final ScrollBody content = new ScrollBody();

    private final ARXScrollPane scroll = new ARXScrollPane(content);

    private final Map<String, MessageCard> cards = new LinkedHashMap<>();

    /** Cards which could not be built, keyed by message ID, so one bad message never blanks the view. */
    private final Map<String, JPanel> errorCards = new LinkedHashMap<>();

    private final ARXButton loadOlder = new ARXButton("以前のメッセージを読み込む", null, ARXButton.Variant.SECONDARY, () -> {
    });

    private final ARXLabel placeholder = new ARXLabel();

    private final JPanel forms = new JPanel(new MigLayout("insets 0, gap 8, wrap 1, fillx, hideMode 3"));

    private final JPanel permissions = new JPanel(new MigLayout("insets 0, gap 8, wrap 1, fillx, hideMode 3"));

    private final Set<ChatMessage> dirty = new HashSet<>();

    private record Entry(String key, List<ChatMessage> messages, boolean assistant) {
    }

    private final Map<String, List<ChatMessage>> groups = new LinkedHashMap<>();

    private final Map<String, String> ownerByMessageId = new LinkedHashMap<>();

    private List<Entry> entries = List.of();

    private final Timer updateTimer;

    private List<PermissionRequest> requests = List.of();

    private List<FormRequest> formRequests = List.of();

    private Runnable loadOlderAction;

    private boolean hasOlder;

    ConversationView(ConversationModel model, Listener listener) {
        super(new MigLayout("insets 0, fill", "[grow,fill]", "[grow,fill]"));
        this.model = model;
        this.listener = listener;
        setOpaque(false);

        content.setOpaque(false);
        placeholder.font(Theme.font(Font.PLAIN, 13)).color(Theme.MUTED);
        placeholder.setHorizontalAlignment(SwingConstants.CENTER);
        placeholder.setText("セッションを選択するか、新しいセッションを作成してください");

        loadOlder.setFont(Theme.font(Font.PLAIN, 11));
        loadOlder.addActionListener(event -> {
            if (loadOlderAction != null) {
                loadOlderAction.run();
            }
        });
        // The button above was created with a no-op action so it always has a listener,
        // and the dynamically bound loadOlderAction decides what pressing it does.

        forms.setOpaque(false);
        permissions.setOpaque(false);

        scroll.setOpaque(false);
        scroll.horizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.verticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        add(scroll, "grow, push");

        updateTimer = new Timer(UPDATE_DELAY, event -> flush());
        updateTimer.setRepeats(false);

        rebuild();
    }

    /** The scroll pane, so the host can install a scroll listener if needed. */
    JScrollPane scrollPane() {
        return scroll;
    }

    void setPlaceholder(String text) {
        placeholder.setText(text == null ? "" : text);
    }

    void setHasOlder(boolean hasOlder, Runnable loadOlderAction) {
        this.hasOlder = hasOlder;
        this.loadOlderAction = loadOlderAction;
        rebuild();
    }

    void setPermissions(List<PermissionRequest> requests) {
        this.requests = requests == null ? List.of() : List.copyOf(requests);
        rebuildPermissions();
        rebuild();
        revalidate();
        repaint();
    }

    void setForms(List<FormRequest> forms) {
        List<FormRequest> next = forms == null ? List.of() : List.copyOf(forms);
        boolean newlyAsked = next.stream().anyMatch(request -> formRequests.stream()
                .noneMatch(existing -> existing.id().equals(request.id())));
        formRequests = next;
        rebuildForms();
        rebuild();
        revalidate();
        repaint();
        if (newlyAsked || isNearBottom()) {
            scrollToBottom();
        }
    }

    /** Reloads all cards from the model after a fresh message page arrived. */
    void sync() {
        sync(false);
    }

    /** Reloads after switching to another session and scrolls to the newest message. */
    void reload() {
        scroll.getVerticalScrollBar().setValue(0);
        sync(false);
        scrollToBottom();
    }

    /** Reloads and brings the newest message into view after the user sent a prompt. */
    void revealLatest() {
        sync(false);
        scrollToBottom();
    }

    /** Keeps the viewport anchored when an older page was prepended. */
    void syncKeepingPosition() {
        sync(true);
    }

    /** Recreates every card so Markdown is rendered with the current theme colours. */
    void refreshTheme() {
        cards.clear();
        errorCards.clear();
        sync();
    }

    /**
     * Builds the display entries: consecutive assistant messages of one turn are grouped together,
     * while user and notice messages stand alone.
     */
    private List<Entry> buildEntries() {
        List<Entry> result = new ArrayList<>();
        List<ChatMessage> group = null;
        for (ChatMessage message : model.messages()) {
            if ("assistant".equals(message.type)) {
                if (!message.visible()) {
                    continue;
                }
                if (group == null) {
                    group = new ArrayList<>();
                }
                group.add(message);
            } else {
                if (!message.visible()) {
                    continue;
                }
                if (group != null) {
                    result.add(new Entry("g:" + group.get(0).id, List.copyOf(group), true));
                    group = null;
                }
                result.add(new Entry("m:" + message.id, List.of(message), false));
            }
        }
        if (group != null) {
            result.add(new Entry("g:" + group.get(0).id, List.copyOf(group), true));
        }
        return result;
    }

    private void sync(boolean keepPosition) {
        JScrollBar bar = scroll.getVerticalScrollBar();
        boolean stick = !keepPosition && isNearBottom();
        int oldValue = bar.getValue();
        int oldHeight = content.getPreferredSize().height;

        entries = buildEntries();
        groups.clear();
        ownerByMessageId.clear();
        Set<String> visible = new HashSet<>();
        for (Entry entry : entries) {
            visible.add(entry.key);
            if (entry.assistant) {
                for (ChatMessage message : entry.messages) {
                    ownerByMessageId.put(message.id, entry.key);
                }
                groups.put(entry.key, entry.messages);
                MessageCard card = cards.get(entry.key);
                if (card == null) {
                    if (errorCards.containsKey(entry.key)) {
                        continue;
                    }
                    try {
                        card = new MessageCard(entry.messages);
                        cards.put(entry.key, card);
                    } catch (RuntimeException | LinkageError failure) {
                        errorCards.put(entry.key, errorCard(failure));
                    }
                } else {
                    try {
                        card.update(entry.messages);
                    } catch (RuntimeException | LinkageError failure) {
                        cards.remove(entry.key);
                        errorCards.put(entry.key, errorCard(failure));
                    }
                }
            } else {
                ChatMessage message = entry.messages.get(0);
                MessageCard card = cards.get(entry.key);
                if (card != null && !card.isFor(message)) {
                    cards.remove(entry.key);
                    card = null;
                }
                if (card == null) {
                    if (errorCards.containsKey(entry.key)) {
                        continue;
                    }
                    try {
                        card = new MessageCard(entry.messages);
                        cards.put(entry.key, card);
                    } catch (RuntimeException | LinkageError failure) {
                        errorCards.put(entry.key, errorCard(failure));
                    }
                } else {
                    try {
                        card.update();
                    } catch (RuntimeException | LinkageError failure) {
                        cards.remove(entry.key);
                        errorCards.put(entry.key, errorCard(failure));
                    }
                }
            }
        }
        cards.keySet().retainAll(visible);
        errorCards.keySet().retainAll(visible);
        rebuild();

        if (keepPosition) {
            content.revalidate();
            content.doLayout();
            int delta = content.getPreferredSize().height - oldHeight;
            SwingUtilities.invokeLater(() -> bar.setValue(oldValue + Math.max(0, delta)));
        } else if (stick) {
            scrollToBottom();
        }
    }

    /** Applies one message which changed through a streaming event. */
    void update(ChatMessage message) {
        if (message == null) {
            return;
        }
        if ("assistant".equals(message.type)) {
            String key = ownerByMessageId.get(message.id);
            if (key == null) {
                sync();
                return;
            }
            MessageCard card = cards.get(key);
            if (card == null) {
                if (!errorCards.containsKey(key)) {
                    sync();
                }
                return;
            }
            List<ChatMessage> group = groups.get(key);
            if (group == null || !containsIdentity(group, message)) {
                sync();
                return;
            }
            boolean stick = isNearBottom();
            try {
                card.update(group);
            } catch (RuntimeException | LinkageError failure) {
                cards.remove(key);
                errorCards.put(key, errorCard(failure));
                rebuild();
                return;
            }
            if (stick) {
                scrollToBottom();
            }
            return;
        }
        String key = "m:" + message.id;
        MessageCard card = cards.get(key);
        if (card == null) {
            if (message.visible() && !errorCards.containsKey(key)) {
                sync();
            }
        } else if (!message.visible()) {
            sync();
        } else {
            boolean stick = isNearBottom();
            try {
                card.update();
            } catch (RuntimeException | LinkageError failure) {
                cards.remove(key);
                errorCards.put(key, errorCard(failure));
                rebuild();
                return;
            }
            if (stick) {
                scrollToBottom();
            }
        }
    }

    private static boolean containsIdentity(List<ChatMessage> group, ChatMessage message) {
        for (ChatMessage item : group) {
            if (item == message) {
                return true;
            }
        }
        return false;
    }

    /** Coalesces rapid delta updates into one repaint every few dozen milliseconds. */
    void scheduleUpdate(ChatMessage message) {
        if (message == null) {
            return;
        }
        dirty.add(message);
        if (!updateTimer.isRunning()) {
            updateTimer.start();
        }
    }

    private void flush() {
        if (dirty.isEmpty()) {
            return;
        }
        List<ChatMessage> batch = new ArrayList<>(dirty);
        dirty.clear();
        for (ChatMessage message : batch) {
            update(message);
        }
    }

    private void rebuildPermissions() {
        permissions.removeAll();
        for (PermissionRequest request : requests) {
            permissions.add(permissionCard(request), "growx, wmin 0");
        }
        permissions.setVisible(!requests.isEmpty());
    }

    private void rebuildForms() {
        forms.removeAll();
        for (FormRequest request : formRequests) {
            forms.add(new FormCard(request, new FormCard.Listener() {
                @Override
                public void submit(java.util.Map<String, Object> answer) {
                    listener.replyForm(request, answer);
                }

                @Override
                public void cancel() {
                    listener.cancelForm(request);
                }
            }), "growx, wmin 0");
        }
        forms.setVisible(!formRequests.isEmpty());
    }

    private JPanel permissionCard(PermissionRequest request) {
        JPanel card = new JPanel(new MigLayout("insets 10 12, gap 5, wrap 1, fillx, hideMode 3"));
        card.setOpaque(true);
        card.setBackground(Theme.mix(Theme.SURFACE, Theme.GOLD, 0.16));
        card.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.GOLD, 1, true),
                BorderFactory.createEmptyBorder(1, 2, 1, 2)));

        ARXLabel title = new ARXLabel("許可が必要です");
        title.font(Theme.font(Font.BOLD, 12)).color(Theme.GOLD);
        card.add(title);

        String action = request.action() == null ? "(不明な操作)" : request.action();
        ARXLabel actionLabel = new ARXLabel(action);
        actionLabel.font(Theme.font(Font.BOLD, 12)).color(Theme.TEXT);
        card.add(actionLabel);

        if (!request.resources().isEmpty()) {
            StringBuilder text = new StringBuilder();
            for (String resource : request.resources()) {
                if (text.length() > 0) {
                    text.append('\n');
                }
                text.append("• ").append(resource);
            }
            ARXWrapLabel resources = new ARXWrapLabel().text(text.toString())
                    .font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED);
            resources.setOpaque(false);
            card.add(resources, "growx, wmin 0");
        }
        if (request.message() != null && !request.message().isBlank()) {
            ARXWrapLabel message = new ARXWrapLabel().text(request.message())
                    .font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED);
            message.setOpaque(false);
            card.add(message, "growx, wmin 0");
        }

        JPanel buttons = new JPanel(new MigLayout("insets 0, gap 6, fillx"));
        buttons.setOpaque(false);
        ARXButton once = new ARXButton("許可", null, ARXButton.Variant.PRIMARY, () -> reply(card, request, "once"));
        ARXButton always = new ARXButton("常に許可", null, ARXButton.Variant.SECONDARY,
                () -> reply(card, request, "always"));
        ARXButton reject = new ARXButton("拒否", null, ARXButton.Variant.DANGER, () -> reply(card, request, "reject"));
        for (ARXButton button : new ARXButton[] {once, always, reject}) {
            button.setFont(Theme.font(Font.PLAIN, 12));
            buttons.add(button);
        }
        card.add(buttons);
        return card;
    }

    private void reply(JPanel card, PermissionRequest request, String decision) {
        card.setVisible(false);
        List<PermissionRequest> remaining = new ArrayList<>(requests);
        remaining.removeIf(item -> item.id().equals(request.id()));
        requests = List.copyOf(remaining);
        rebuildPermissions();
        content.revalidate();
        content.repaint();
        revalidate();
        repaint();
        listener.replyPermission(request, decision);
    }

    private JPanel errorCard(Throwable failure) {
        JPanel panel = new JPanel(new MigLayout("insets 10 12, gap 4, wrap 1, fillx, hideMode 3"));
        panel.setOpaque(true);
        panel.setBackground(Theme.SURFACE);
        panel.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.DANGER, 1, true),
                BorderFactory.createEmptyBorder(1, 2, 1, 2)));
        ARXLabel title = new ARXLabel("このメッセージを表示できませんでした");
        title.font(Theme.font(Font.BOLD, 12)).color(Theme.DANGER);
        panel.add(title);
        String reason = failure.getMessage();
        String detail = failure.getClass().getSimpleName() + (reason == null || reason.isBlank() ? "" : ": " + reason);
        ARXWrapLabel label = new ARXWrapLabel().text(detail).font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED);
        label.setOpaque(false);
        panel.add(label, "growx, wmin 0");
        return panel;
    }

    private void rebuild() {
        content.removeAll();
        if (hasOlder) {
            content.add(loadOlder, "alignx center");
        }
        int visibleCount = 0;
        for (Entry entry : entries) {
            Object component = cards.get(entry.key);
            if (component == null) {
                component = errorCards.get(entry.key);
            }
            if (component instanceof java.awt.Component swing) {
                boolean user = !entry.assistant && entry.messages.size() == 1
                        && "user".equals(entry.messages.get(0).type);
                content.add(swing, user ? "growx, wmin 0, gaptop 20" : "growx, wmin 0");
                visibleCount++;
            }
        }
        content.add(forms, "growx, wmin 0");
        content.add(permissions, "growx, wmin 0");
        if (visibleCount == 0 && requests.isEmpty() && formRequests.isEmpty()) {
            content.add(placeholder, "growx, wmin 0, gaptop 40");
        }
        content.revalidate();
        content.repaint();
    }

    private boolean isNearBottom() {
        JScrollBar bar = scroll.getVerticalScrollBar();
        return bar.getValue() + bar.getVisibleAmount() >= bar.getMaximum() - 80;
    }

    /** Lays the current content out and pins the viewport to the newest line. */
    private void scrollToBottom() {
        pinToBottom();
        // Wrapped labels can remeasure after their real width is assigned on the next layout pass.
        SwingUtilities.invokeLater(this::pinToBottom);
    }

    private void pinToBottom() {
        content.revalidate();
        scroll.revalidate();
        scroll.validate();
        JViewport viewport = scroll.getViewport();
        int y = Math.max(0, viewport.getView().getHeight() - viewport.getExtentSize().height);
        viewport.setViewPosition(new Point(0, y));
    }

    /** A body whose width follows the viewport so wide Markdown and cards wrap correctly. */
    private static final class ScrollBody extends JPanel implements Scrollable {

        ScrollBody() {
            super(new MigLayout("insets 18 22 20 22, gap 10, wrap 1, fillx, hideMode 3"));
            setOpaque(false);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return 24;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(48, visible.height - 48);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }
}
