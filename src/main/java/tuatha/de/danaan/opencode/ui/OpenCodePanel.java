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
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import laevatain.component.ARXButton;
import laevatain.component.ARXCheckBox;
import laevatain.component.ARXComboBox;
import laevatain.component.ARXContextMenu;
import laevatain.component.ARXLabel;
import laevatain.component.ARXSearchField;
import laevatain.component.ARXSplitPane;
import laevatain.component.ARXToast;
import laevatain.component.ARXWrapLabel;
import laevatain.composite.ARXNavList;
import laevatain.composite.ARXSectionHeader;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.opencode.AgentInfo;
import tuatha.de.danaan.opencode.Attachment;
import tuatha.de.danaan.opencode.ChatMessage;
import tuatha.de.danaan.opencode.ConversationModel;
import tuatha.de.danaan.opencode.ModelOption;
import tuatha.de.danaan.opencode.ModelRef;
import tuatha.de.danaan.opencode.OpenCodeClient;
import tuatha.de.danaan.opencode.OpenCodeEvent;
import tuatha.de.danaan.opencode.OpenCodeEvents;
import tuatha.de.danaan.opencode.OpenCodeException;
import tuatha.de.danaan.opencode.OpenCodeServerLauncher;
import tuatha.de.danaan.opencode.OpenCodeSettings;
import tuatha.de.danaan.opencode.PermissionRequest;
import tuatha.de.danaan.opencode.SessionInfo;
import tuatha.de.danaan.opencode.SessionPage;

/**
 * The OpenCode activity: sessions and conversations over the OpenCode server's HTTP API. It needs
 * no terminal and shares the session store and background service with the TUI.
 */
public final class OpenCodePanel extends JPanel {

    private static final int SESSION_REFRESH_DELAY = 160;

    private static final int MESSAGE_RESYNC_DELAY = 120;

    private final Supplier<Path> defaultDirectory;

    private final OpenCodeClient client = new OpenCodeClient();

    private final OpenCodeEvents events = new OpenCodeEvents();

    private final OpenCodeSettings settings = OpenCodeSettings.get();

    private final ConversationModel model = new ConversationModel();

    private final ARXNavList sessionList = new ARXNavList();

    private final ARXSearchField search = new ARXSearchField("セッションを検索", Icons.search(14, Theme.MUTED), 250);

    private final ARXCheckBox allDirectories = new ARXCheckBox("すべてのフォルダ", settings.allDirectories.get());

    private final ARXLabel directoryLabel = new ARXLabel();

    private final ARXWrapLabel banner = new ARXWrapLabel();

    private final ARXComboBox<AgentInfo> agentBox = new ARXComboBox<>();

    private final ARXComboBox<ModelOption> modelBox = new ARXComboBox<>();

    private final ARXComboBox<VariantChoice> variantBox = new ARXComboBox<>();

    private final ConversationView conversation;

    private final Composer composer;

    private final Timer sessionRefreshTimer;

    private final Timer messageResyncTimer;

    private final Runnable themeListener;

    private boolean themeRegistered;

    private List<SessionInfo> sessions = List.of();

    private final Map<String, SessionInfo> sessionById = new LinkedHashMap<>();

    private final Set<String> busySessions = new LinkedHashSet<>();

    private final Set<String> unreadSessions = new HashSet<>();

    private final Map<String, List<PermissionRequest>> permissions = new HashMap<>();

    private String activeSessionId;

    private SessionInfo activeSession;

    private String olderCursor;

    private boolean loadingOlder;

    private List<AgentInfo> agents = List.of();

    private List<ModelOption> models = List.of();

    private boolean updatingSelectors;

    private boolean sending;

    private boolean initialized;

    private boolean visible;

    private String lastDirectoryKey;

    private int sessionsGeneration;

    private int messagesGeneration;

    private int selectorsGeneration;

    private boolean lastUnread;

    private OpenCodeEvents.Status connectionStatus = OpenCodeEvents.Status.DISCONNECTED;

    private final AtomicBoolean startingServer = new AtomicBoolean();

    private volatile long lastStartAttempt;

    private volatile boolean serverStarting;

    private volatile boolean closed;

    private Consumer<Boolean> unreadListener = value -> {
    };

    private final OpenCodeEvents.Listener eventListener = new OpenCodeEvents.Listener() {
        @Override
        public void onEvent(OpenCodeEvent event) {
            SwingUtilities.invokeLater(() -> handleEvent(event));
        }

        @Override
        public void onStatus(OpenCodeEvents.Status status) {
            SwingUtilities.invokeLater(() -> handleStatus(status));
        }
    };

    public OpenCodePanel(Supplier<Path> defaultDirectory) {
        super(new MigLayout("insets 0, gap 0, fill", "[grow,fill]", "[grow,fill]"));
        this.defaultDirectory = defaultDirectory == null ? () -> Path.of(System.getProperty("user.home"))
                : defaultDirectory;
        setOpaque(true);
        setBackground(Theme.BACKGROUND);

        conversation = new ConversationView(model, this::replyPermission);
        composer = new Composer(new Composer.Listener() {
            @Override
            public void send(String text, List<Attachment> attachments) {
                submit(text, attachments);
            }

            @Override
            public void stop() {
                stopActive();
            }
        });

        sessionRefreshTimer = new Timer(SESSION_REFRESH_DELAY, event -> refreshSessions());
        sessionRefreshTimer.setRepeats(false);
        messageResyncTimer = new Timer(MESSAGE_RESYNC_DELAY, event -> loadActiveMessages(false));
        messageResyncTimer.setRepeats(false);
        themeListener = () -> {
            conversation.refreshTheme();
            updateSidebar();
        };

        agentBox.searchable("エージェントを検索");
        agentBox.setToolTipText("セッションで使うエージェント");
        modelBox.searchable("モデルを検索");
        modelBox.setToolTipText("セッションで使うモデル");
        variantBox.setToolTipText("モデルのバリアント");
        agentBox.onSelected(selectedAgent());
        modelBox.onSelected(selectedModel());
        variantBox.onSelected(selectedVariant());

        ARXSplitPane split = new ARXSplitPane(JSplitPane.HORIZONTAL_SPLIT, sidebarPane(), mainPane())
                .lineDivider().background(Theme.BACKGROUND).dividerSize(5).resizeWeight(0.0).continuousLayout(true);
        split.setBorder(BorderFactory.createEmptyBorder());
        add(split, "grow, push");

        updateHeader();
        updateBusyUi();
        updatePlaceholder();
    }

    // ------------------------------------------------------------------
    // lifecycle
    // ------------------------------------------------------------------

    /** Called when the activity becomes visible. Starts the event stream and loads the sessions. */
    public void onShown() {
        visible = true;
        boolean first = !initialized;
        if (first) {
            initialized = true;
            events.start(eventListener);
            refreshSelectors();
        }
        String key = directoryKey(currentDirectory());
        if (first || !key.equals(lastDirectoryKey) || sessions.isEmpty()) {
            refreshSessions();
        }
        if (!first && !key.equals(lastDirectoryKey)) {
            refreshSelectors();
        }
        if (!unreadSessions.isEmpty()) {
            unreadSessions.clear();
            refreshUnread();
            updateSidebar();
        }
        composer.focusInput();
    }

    /** Called when another activity is shown. The event stream keeps running so completions arrive. */
    public void onHidden() {
        visible = false;
    }

    /** Receives whether any session has an unread completion or pending permission. */
    public void onUnreadChanged(Consumer<Boolean> listener) {
        unreadListener = listener == null ? value -> {
        } : listener;
    }

    @Override
    public void addNotify() {
        super.addNotify();
        if (!themeRegistered) {
            themeRegistered = true;
            Theme.onChange(themeListener);
        }
    }

    @Override
    public void removeNotify() {
        if (themeRegistered) {
            themeRegistered = false;
            Theme.removeOnChange(themeListener);
        }
        super.removeNotify();
    }

    /** Stops the background event stream when the application closes. */
    public void close() {
        closed = true;
        events.stop();
        sessionRefreshTimer.stop();
        messageResyncTimer.stop();
    }

    // ------------------------------------------------------------------
    // layout
    // ------------------------------------------------------------------

    private JComponent sidebarPane() {
        sessionList.setOnSelect(this::selectSession);
        sessionList.setMenu(row -> sessionMenu(row.key()));

        search.onQueryChanged(text -> sessionRefreshTimer.restart());
        allDirectories.setOpaque(false);
        allDirectories.setFont(Theme.font(Font.PLAIN, 11));
        allDirectories.setForeground(Theme.MUTED);
        allDirectories.setFocusable(false);
        allDirectories.addActionListener(event -> {
            boolean value = allDirectories.isSelected();
            if (settings.allDirectories.get() != value) {
                settings.allDirectories.set(value);
                refreshSessions();
            }
        });

        JPanel controls = new JPanel(new MigLayout("insets 0, gap 6, wrap 1, fillx, hideMode 3"));
        controls.setOpaque(false);
        search.setMinimumSize(new Dimension(0, search.getPreferredSize().height));
        controls.add(search, "growx, wmin 0");
        controls.add(allDirectories, "growx");

        Supplier<ARXButton> refresh = () -> {
            ARXButton button = new ARXButton((String) null, Icons.refresh(), ARXButton.Variant.SECONDARY, this::refreshAll);
            button.setToolTipText("セッション一覧を更新");
            return button;
        };
        Supplier<ARXButton> create = () -> {
            ARXButton button = new ARXButton((String) null, Icons.plus(), ARXButton.Variant.SECONDARY, this::newSession);
            button.setToolTipText("新しいセッション");
            return button;
        };

        JScrollPane scroll = sessionList.scrolled();
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Theme.SIDEBAR);

        JPanel panel = new JPanel(new MigLayout("insets 14 12 8 12, gap 0, flowy, fillx, hideMode 3"));
        panel.setOpaque(true);
        panel.setBackground(Theme.SIDEBAR);
        panel.setMinimumSize(new Dimension(Theme.scale(200), 0));
        panel.setPreferredSize(new Dimension(Theme.scale(300), 0));
        panel.add(new ARXSectionHeader("OpenCode", List.of(refresh, create)), "growx");
        panel.add(controls, "growx, gaptop 6, gapbottom 8");
        panel.add(scroll, "grow, push");
        return panel;
    }

    private JComponent mainPane() {
        JPanel pane = new JPanel(new MigLayout("insets 0, gap 0, wrap 1, fill, fillx, hideMode 3"));
        pane.setOpaque(true);
        pane.setBackground(Theme.BACKGROUND);

        banner.setOpaque(true);
        banner.setForeground(Theme.DANGER);
        banner.setBackground(Theme.mix(Theme.BACKGROUND, Theme.DANGER, 0.14));
        banner.setBorder(BorderFactory.createEmptyBorder(8, 18, 8, 18));
        banner.font(Theme.font(Font.PLAIN, 12));
        banner.setVisible(false);
        pane.add(banner, "growx, wmin 0, hidemode 3");

        pane.add(conversation, "grow, push");
        pane.add(composer, "growx, wmin 0");
        pane.add(controlBar(), "growx, wmin 0");
        return pane;
    }

    /** The status line below the composer: working directory and the model selectors. */
    private JComponent controlBar() {
        JPanel bar = new JPanel(new MigLayout("insets 0 18 10 18, gap 8, fillx", "[grow,fill]6[]"));
        bar.setOpaque(true);
        bar.setBackground(Theme.BACKGROUND);

        directoryLabel.font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);
        JPanel selectors = new JPanel(new MigLayout("insets 0, gap 5, fillx", "[]4[]8[]4[]8[]4[]"));
        selectors.setOpaque(false);
        selectors.add(caption("エージェント"));
        selectors.add(agentBox, "w 130!");
        selectors.add(caption("モデル"));
        selectors.add(modelBox, "w 260!");
        selectors.add(caption("バリアント"));
        selectors.add(variantBox, "w 90!");

        bar.add(directoryLabel, "growx, wmin 0");
        bar.add(selectors);
        return bar;
    }

    private static ARXLabel caption(String text) {
        ARXLabel label = new ARXLabel(text);
        label.font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);
        return label;
    }

    // ------------------------------------------------------------------
    // selectors
    // ------------------------------------------------------------------

    private Consumer<AgentInfo> selectedAgent() {
        return agent -> {
            if (updatingSelectors || agent == null || activeSessionId == null) {
                return;
            }
            changeAgent(agent);
        };
    }

    private Consumer<ModelOption> selectedModel() {
        return model -> {
            if (updatingSelectors || model == null) {
                return;
            }
            populateVariants(model, null);
            if (activeSessionId != null) {
                changeModel(model, currentVariant());
            }
        };
    }

    private Consumer<VariantChoice> selectedVariant() {
        return choice -> {
            if (updatingSelectors || choice == null || activeSessionId == null) {
                return;
            }
            ModelOption model = selectedModelOption();
            if (model != null) {
                changeModel(model, choice.variant());
            }
        };
    }

    private ModelOption selectedModelOption() {
        Object selected = modelBox.getSelectedItem();
        return selected instanceof ModelOption option ? option : null;
    }

    private String currentVariant() {
        Object selected = variantBox.getSelectedItem();
        return selected instanceof VariantChoice choice ? choice.variant() : null;
    }

    private void refreshSelectors() {
        int generation = ++selectorsGeneration;
        Path directory = currentDirectory();
        Thread.ofVirtual().name("danaan-opencode-selectors").start(() -> {
            try {
                List<AgentInfo> loadedAgents = new ArrayList<>();
                for (AgentInfo agent : client.agents(directory)) {
                    if (agent.selectable()) {
                        loadedAgents.add(agent);
                    }
                }
                List<ModelOption> loadedModels = client.models(directory);
                loadedModels.sort(Comparator.comparing(ModelOption::label, String.CASE_INSENSITIVE_ORDER));
                SwingUtilities.invokeLater(() -> {
                    if (generation != selectorsGeneration) {
                        return;
                    }
                    agents = loadedAgents;
                    models = loadedModels;
                    updatingSelectors = true;
                    try {
                        agentBox.removeAllItems();
                        for (AgentInfo agent : agents) {
                            agentBox.addItem(agent);
                        }
                        modelBox.removeAllItems();
                        for (ModelOption option : models) {
                            modelBox.addItem(option);
                        }
                    } finally {
                        updatingSelectors = false;
                    }
                    syncSelectorsFromSession();
                });
            } catch (OpenCodeException e) {
                // Selectors are best effort; the next reconnect or refresh retries.
            }
        });
    }

    private void syncSelectorsFromSession() {
        updatingSelectors = true;
        try {
            if (activeSession == null || activeSessionId == null) {
                agentBox.setSelectedIndex(-1);
                modelBox.setSelectedIndex(-1);
                populateVariants(null, null);
                return;
            }
            String agentId = activeSession.agent();
            if (agentId != null && !agentId.isBlank()) {
                AgentInfo agent = findAgent(agentId);
                if (agent == null) {
                    agent = new AgentInfo(agentId, agentId, null, null, false, null);
                    agentBox.addItem(agent);
                }
                if (!Objects.equals(agentBox.getSelectedItem(), agent)) {
                    agentBox.setSelectedItem(agent);
                }
            } else {
                agentBox.setSelectedIndex(-1);
            }
            ModelRef ref = activeSession.model();
            if (ref != null) {
                ModelOption option = findModel(ref);
                if (option == null) {
                    option = new ModelOption(ref.id(), ref.providerID(), ref.id(), List.of());
                    modelBox.addItem(option);
                }
                if (!Objects.equals(modelBox.getSelectedItem(), option)) {
                    modelBox.setSelectedItem(option);
                }
                populateVariants(option, ref.normalizedVariant());
            } else {
                modelBox.setSelectedIndex(-1);
                populateVariants(null, null);
            }
        } finally {
            updatingSelectors = false;
        }
    }

    private AgentInfo findAgent(String id) {
        for (int i = 0; i < agentBox.getItemCount(); i++) {
            AgentInfo agent = agentBox.getItemAt(i);
            if (agent != null && id.equals(agent.id())) {
                return agent;
            }
        }
        return null;
    }

    private ModelOption findModel(ModelRef ref) {
        for (int i = 0; i < modelBox.getItemCount(); i++) {
            ModelOption option = modelBox.getItemAt(i);
            if (option != null && ref.providerID().equals(option.providerID()) && ref.id().equals(option.modelID())) {
                return option;
            }
        }
        return null;
    }

    private void populateVariants(ModelOption model, String selected) {
        boolean previous = updatingSelectors;
        updatingSelectors = true;
        try {
            variantBox.removeAllItems();
            if (model == null) {
                return;
            }
            List<VariantChoice> choices = new ArrayList<>();
            VariantChoice chosen = new VariantChoice("既定", null);
            choices.add(chosen);
            for (String variant : model.variants()) {
                VariantChoice choice = new VariantChoice(variant, variant);
                choices.add(choice);
                if (variant.equals(selected)) {
                    chosen = choice;
                }
            }
            if (selected != null) {
                boolean found = choices.stream().anyMatch(choice -> selected.equals(choice.variant()));
                if (!found) {
                    chosen = new VariantChoice(selected, selected);
                    choices.add(chosen);
                }
            }
            for (VariantChoice choice : choices) {
                variantBox.addItem(choice);
            }
            variantBox.setSelectedItem(chosen);
        } finally {
            updatingSelectors = previous;
        }
    }

    private void changeAgent(AgentInfo agent) {
        String sessionId = activeSessionId;
        if (sessionId == null) {
            return;
        }
        Thread.ofVirtual().name("danaan-opencode-agent").start(() -> {
            try {
                client.selectAgent(sessionId, agent.id());
                SwingUtilities.invokeLater(() -> {
                    if (sessionId.equals(activeSessionId) && activeSession != null) {
                        activeSession = activeSession.withAgent(agent.id());
                        replaceSession(activeSession);
                        updateHeader();
                    }
                    refreshSessionsSoon();
                });
            } catch (OpenCodeException e) {
                SwingUtilities.invokeLater(() -> {
                    reportError(e);
                    syncSelectorsFromSession();
                });
            }
        });
    }

    private void changeModel(ModelOption option, String variant) {
        String sessionId = activeSessionId;
        if (sessionId == null) {
            return;
        }
        ModelRef ref = option.ref(variant);
        Thread.ofVirtual().name("danaan-opencode-model").start(() -> {
            try {
                client.selectModel(sessionId, ref);
                SwingUtilities.invokeLater(() -> {
                    if (sessionId.equals(activeSessionId) && activeSession != null) {
                        activeSession = activeSession.withModel(ref);
                        replaceSession(activeSession);
                        updateHeader();
                    }
                    refreshSessionsSoon();
                });
            } catch (OpenCodeException e) {
                SwingUtilities.invokeLater(() -> {
                    reportError(e);
                    syncSelectorsFromSession();
                });
            }
        });
    }

    // ------------------------------------------------------------------
    // sessions and messages
    // ------------------------------------------------------------------

    private void refreshAll() {
        events.start(eventListener);
        refreshSessions();
        refreshSelectors();
        if (activeSessionId != null) {
            loadActiveMessages(false);
            loadActivePermissions();
        }
    }

    private void refreshSessionsSoon() {
        if (sessionRefreshTimer.isRunning()) {
            sessionRefreshTimer.restart();
        } else {
            sessionRefreshTimer.start();
        }
    }

    private void scheduleMessagesRefresh() {
        if (activeSessionId == null) {
            return;
        }
        messageResyncTimer.restart();
    }

    private void refreshSessions() {
        int generation = ++sessionsGeneration;
        Path directory = allDirectories.isSelected() ? null : currentDirectory();
        String query = search.query();
        Thread.ofVirtual().name("danaan-opencode-sessions").start(() -> {
            try {
                List<SessionInfo> list = client.sessions(directory, query == null || query.isEmpty() ? null : query);
                Set<String> active = null;
                try {
                    active = client.activeSessions();
                } catch (OpenCodeException e) {
                    // The per-session execution events still drive the busy marker.
                }
                Set<String> activeIds = active;
                SwingUtilities.invokeLater(() -> {
                    if (generation != sessionsGeneration) {
                        return;
                    }
                    applySessions(list, activeIds);
                });
            } catch (OpenCodeException e) {
                SwingUtilities.invokeLater(() -> {
                    if (generation == sessionsGeneration) {
                        reportError(e);
                    }
                });
            }
        });
    }

    private void applySessions(List<SessionInfo> list, Set<String> activeIds) {
        sessions = list == null ? List.of() : list;
        sessionById.clear();
        for (SessionInfo session : sessions) {
            sessionById.put(session.id(), session);
        }
        if (activeIds != null) {
            busySessions.clear();
            busySessions.addAll(activeIds);
        }
        if (activeSessionId != null) {
            SessionInfo fresh = sessionById.get(activeSessionId);
            if (fresh != null) {
                activeSession = fresh;
            }
        }
        clearBanner();

        Path current = currentDirectory();
        String key = directoryKey(current);
        boolean directoryChanged = !key.equals(lastDirectoryKey);
        lastDirectoryKey = key;

        boolean needChoose = activeSessionId == null;
        if (!allDirectories.isSelected() && directoryChanged) {
            needChoose = true;
        }
        if (needChoose) {
            SessionInfo target = null;
            String preferred = settings.lastSession(current);
            for (SessionInfo session : sessions) {
                if (session.id().equals(preferred)) {
                    target = session;
                    break;
                }
            }
            if (target == null && !sessions.isEmpty()) {
                target = sessions.get(0);
            }
            if (target != null) {
                selectSession(target.id());
            } else {
                clearActiveSession();
            }
        }
        updateSidebar();
        updateHeader();
        updateBusyUi();
        updatePlaceholder();
    }

    private void selectSession(String id) {
        if (id == null || (!sessionById.containsKey(id) && !id.equals(activeSessionId))) {
            return;
        }
        if (id.equals(activeSessionId) && activeSession != null) {
            if (unreadSessions.remove(id)) {
                refreshUnread();
                updateSidebar();
            }
            composer.focusInput();
            return;
        }
        activeSessionId = id;
        activeSession = sessionById.get(id);
        unreadSessions.remove(id);
        refreshUnread();
        if (sessionList.row(id) != null) {
            sessionList.setSelected(id);
        }
        if (activeSession != null) {
            settings.rememberSession(activeSession.directory() == null ? currentDirectory() : activeSession.directory(), id);
        }
        model.load(List.of());
        olderCursor = null;
        loadingOlder = false;
        conversation.setHasOlder(false, null);
        conversation.setPermissions(permissionsFor(id));
        updatePlaceholder();
        conversation.reload();
        updateHeader();
        updateBusyUi();
        updateSidebar();
        loadActiveMessages(true);
        loadActivePermissions();
        composer.focusInput();
    }

    private void clearActiveSession() {
        activeSessionId = null;
        activeSession = null;
        messagesGeneration++;
        model.load(List.of());
        olderCursor = null;
        loadingOlder = false;
        conversation.setHasOlder(false, null);
        conversation.setPermissions(List.of());
        updatePlaceholder();
        conversation.reload();
        updateHeader();
        updateBusyUi();
    }

    private void loadActiveMessages(boolean jumpToBottom) {
        String sessionId = activeSessionId;
        if (sessionId == null) {
            return;
        }
        int generation = ++messagesGeneration;
        Thread.ofVirtual().name("danaan-opencode-messages").start(() -> {
            try {
                SessionPage page = client.messages(sessionId, null);
                SwingUtilities.invokeLater(() -> {
                    if (generation != messagesGeneration || !sessionId.equals(activeSessionId)) {
                        return;
                    }
                    try {
                        model.load(page.messages());
                        model.markFinished();
                        olderCursor = page.olderCursor();
                        conversation.setHasOlder(olderCursor != null, this::loadOlder);
                        if (jumpToBottom) {
                            conversation.reload();
                        } else {
                            conversation.sync();
                        }
                        conversation.setPermissions(permissionsFor(sessionId));
                        clearBanner();
                        updatePlaceholder();
                    } catch (RuntimeException | LinkageError failure) {
                        reportError(new OpenCodeException(0, "会話の表示に失敗しました: " + failure, failure));
                    }
                });
            } catch (OpenCodeException e) {
                SwingUtilities.invokeLater(() -> {
                    if (generation == messagesGeneration && sessionId.equals(activeSessionId)) {
                        reportError(e);
                    }
                });
            }
        });
    }

    private void loadOlder() {
        String sessionId = activeSessionId;
        String cursor = olderCursor;
        if (sessionId == null || cursor == null || cursor.isBlank() || loadingOlder) {
            return;
        }
        loadingOlder = true;
        Thread.ofVirtual().name("danaan-opencode-older").start(() -> {
            try {
                SessionPage page = client.messages(sessionId, cursor);
                SwingUtilities.invokeLater(() -> {
                    loadingOlder = false;
                    if (!sessionId.equals(activeSessionId)) {
                        return;
                    }
                    olderCursor = page.olderCursor();
                    model.prepend(page.messages());
                    conversation.setHasOlder(olderCursor != null, this::loadOlder);
                    conversation.syncKeepingPosition();
                    updatePlaceholder();
                });
            } catch (OpenCodeException e) {
                SwingUtilities.invokeLater(() -> {
                    loadingOlder = false;
                    reportError(e);
                });
            }
        });
    }

    private void loadActivePermissions() {
        String sessionId = activeSessionId;
        if (sessionId == null) {
            return;
        }
        Thread.ofVirtual().name("danaan-opencode-permissions").start(() -> {
            try {
                List<PermissionRequest> list = client.permissions(sessionId);
                SwingUtilities.invokeLater(() -> {
                    if (!sessionId.equals(activeSessionId)) {
                        return;
                    }
                    permissions.put(sessionId, list);
                    conversation.setPermissions(list);
                });
            } catch (OpenCodeException e) {
                // Permission lists are refreshed on reconnect and by live events.
            }
        });
    }

    private void newSession() {
        Path directory = currentDirectory();
        Thread.ofVirtual().name("danaan-opencode-create").start(() -> {
            try {
                SessionInfo created = client.createSession(directory, null, null);
                SwingUtilities.invokeLater(() -> {
                    onSessionCreated(created);
                    composer.focusInput();
                });
            } catch (OpenCodeException e) {
                SwingUtilities.invokeLater(() -> reportError(e));
            }
        });
    }

    private void onSessionCreated(SessionInfo created) {
        if (created == null || created.id() == null) {
            return;
        }
        sessionById.put(created.id(), created);
        List<SessionInfo> updated = new ArrayList<>(sessions);
        updated.removeIf(session -> session.id().equals(created.id()));
        updated.add(0, created);
        sessions = updated;
        clearBanner();
        updateSidebar();
        selectSession(created.id());
    }

    private void submit(String text, List<Attachment> attachments) {
        if (sending) {
            return;
        }
        String sessionId = activeSessionId;
        if (sessionId == null) {
            sending = true;
            composer.setSending(true);
            Path directory = currentDirectory();
            Thread.ofVirtual().name("danaan-opencode-create-send").start(() -> {
                try {
                    SessionInfo created = client.createSession(directory, null, null);
                    SwingUtilities.invokeLater(() -> {
                        sending = false;
                        composer.setSending(false);
                        onSessionCreated(created);
                        sendTo(created.id(), text, attachments);
                    });
                } catch (OpenCodeException e) {
                    SwingUtilities.invokeLater(() -> {
                        sending = false;
                        composer.setSending(false);
                        reportError(e);
                    });
                }
            });
            return;
        }
        sendTo(sessionId, text, attachments);
    }

    private void sendTo(String sessionId, String text, List<Attachment> attachments) {
        if (sending) {
            return;
        }
        sending = true;
        composer.setSending(true);
        Thread.ofVirtual().name("danaan-opencode-prompt").start(() -> {
            try {
                client.prompt(sessionId, text, attachments);
                SwingUtilities.invokeLater(() -> {
                    sending = false;
                    composer.setSending(false);
                    if (sessionId.equals(activeSessionId)) {
                        composer.clearInput();
                        composer.focusInput();
                    }
                    busySessions.add(sessionId);
                    clearBanner();
                    updateBusyUi();
                    if (sessionId.equals(activeSessionId)) {
                        scheduleMessagesRefresh();
                    }
                    refreshSessionsSoon();
                });
            } catch (OpenCodeException e) {
                SwingUtilities.invokeLater(() -> {
                    sending = false;
                    composer.setSending(false);
                    reportError(e);
                });
            }
        });
    }

    private void stopActive() {
        String sessionId = activeSessionId;
        if (sessionId == null) {
            return;
        }
        Thread.ofVirtual().name("danaan-opencode-interrupt").start(() -> {
            try {
                client.interrupt(sessionId);
                SwingUtilities.invokeLater(() -> {
                    busySessions.remove(sessionId);
                    updateBusyUi();
                    if (sessionId.equals(activeSessionId)) {
                        scheduleMessagesRefresh();
                    }
                    refreshSessionsSoon();
                });
            } catch (OpenCodeException e) {
                SwingUtilities.invokeLater(() -> reportError(e));
            }
        });
    }

    private void replyPermission(PermissionRequest request, String decision) {
        String sessionId = request.sessionID() != null && !request.sessionID().isBlank() ? request.sessionID()
                : activeSessionId;
        if (sessionId == null) {
            return;
        }
        Thread.ofVirtual().name("danaan-opencode-permission").start(() -> {
            try {
                client.replyPermission(sessionId, request.id(), decision);
                SwingUtilities.invokeLater(() -> {
                    removePermission(sessionId, request.id());
                    if (sessionId.equals(activeSessionId)) {
                        conversation.setPermissions(permissionsFor(sessionId));
                    }
                    refreshSessionsSoon();
                });
            } catch (OpenCodeException e) {
                SwingUtilities.invokeLater(() -> {
                    reportError(e);
                    if (sessionId.equals(activeSessionId)) {
                        loadActivePermissions();
                    }
                });
            }
        });
    }

    private void removePermission(String sessionId, String requestId) {
        List<PermissionRequest> list = permissions.get(sessionId);
        if (list == null) {
            return;
        }
        List<PermissionRequest> remaining = new ArrayList<>(list);
        remaining.removeIf(item -> item.id().equals(requestId));
        permissions.put(sessionId, List.copyOf(remaining));
    }

    private List<PermissionRequest> permissionsFor(String sessionId) {
        return permissions.getOrDefault(sessionId, List.of());
    }

    private void renameSession(SessionInfo session) {
        Object input = JOptionPane.showInputDialog(this, "セッションの名前", session.title() == null ? "" : session.title());
        if (!(input instanceof String title) || title.isBlank() || title.equals(session.title())) {
            return;
        }
        Thread.ofVirtual().name("danaan-opencode-rename").start(() -> {
            try {
                client.renameSession(session.id(), title);
                SwingUtilities.invokeLater(() -> {
                    updateSession(session.withTitle(title));
                    updateSidebar();
                    updateHeader();
                });
            } catch (OpenCodeException e) {
                SwingUtilities.invokeLater(() -> reportError(e));
            }
        });
    }

    private void deleteSession(SessionInfo session) {
        int choice = JOptionPane.showConfirmDialog(this, "セッション「" + session.displayTitle() + "」を削除しますか？",
                "セッションを削除", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (choice != JOptionPane.YES_OPTION) {
            return;
        }
        Thread.ofVirtual().name("danaan-opencode-delete").start(() -> {
            try {
                client.deleteSession(session.id());
                SwingUtilities.invokeLater(() -> removeSession(session.id()));
            } catch (OpenCodeException e) {
                SwingUtilities.invokeLater(() -> reportError(e));
            }
        });
    }

    private void removeSession(String sessionId) {
        List<SessionInfo> updated = new ArrayList<>(sessions);
        updated.removeIf(item -> item.id().equals(sessionId));
        sessions = updated;
        sessionById.remove(sessionId);
        busySessions.remove(sessionId);
        unreadSessions.remove(sessionId);
        permissions.remove(sessionId);
        if (sessionId.equals(activeSessionId)) {
            clearActiveSession();
        }
        refreshUnread();
        updateSidebar();
        refreshSessionsSoon();
    }

    private JPopupMenu sessionMenu(String id) {
        SessionInfo session = sessionById.get(id);
        return ARXContextMenu.of(menu -> {
            if (session != null) {
                menu.menu("名前を変更").action(() -> renameSession(session));
                menu.separator();
                menu.menu("削除").action(() -> deleteSession(session));
            }
        });
    }

    // ------------------------------------------------------------------
    // events
    // ------------------------------------------------------------------

    private void handleStatus(OpenCodeEvents.Status status) {
        OpenCodeEvents.Status previous = connectionStatus;
        connectionStatus = status;
        if (status == OpenCodeEvents.Status.DISCONNECTED) {
            ensureServerStarted();
        }
        if (status == OpenCodeEvents.Status.CONNECTED && previous != OpenCodeEvents.Status.CONNECTED) {
            clearBanner();
            if (initialized) {
                refreshAll();
            }
        }
    }

    /**
     * Starts the shared OpenCode service when it is not running. Returns true while a start attempt
     * is running (or was just triggered), so callers can suppress the connection error banner.
     */
    private boolean ensureServerStarted() {
        if (closed) {
            return false;
        }
        if (serverStarting) {
            return true;
        }
        long now = System.currentTimeMillis();
        if (now - lastStartAttempt < 2500) {
            return false;
        }
        if (!startingServer.compareAndSet(false, true)) {
            return true;
        }
        lastStartAttempt = now;
        serverStarting = true;
        Thread.ofVirtual().name("danaan-opencode-server-start").start(() -> {
            OpenCodeServerLauncher.Result result = OpenCodeServerLauncher.start();
            SwingUtilities.invokeLater(() -> {
                serverStarting = false;
                startingServer.set(false);
                lastStartAttempt = System.currentTimeMillis();
                if (result.success()) {
                    client.refreshService();
                    clearBanner();
                    refreshAll();
                } else {
                    showBanner("OpenCode サーバーを起動できませんでした: " + result.detail());
                }
            });
        });
        return true;
    }

    private void handleEvent(OpenCodeEvent event) {
        String type = event.type();
        if (type == null) {
            return;
        }
        String sessionId = event.sessionId();
        boolean active = isActive(sessionId);
        switch (type) {
        case "session.text.started" -> streaming(event, active, () -> {
            model.textStarted(event.assistantMessageId());
            conversation.update(model.message(event.assistantMessageId()));
        });
        case "session.text.delta" -> streaming(event, active, () -> {
            model.textDelta(event.assistantMessageId(), event.delta());
            conversation.scheduleUpdate(model.message(event.assistantMessageId()));
        });
        case "session.text.ended" -> streaming(event, active, () -> {
            model.textEnded(event.assistantMessageId(), event.text());
            conversation.update(model.message(event.assistantMessageId()));
        });
        case "session.reasoning.started" -> streaming(event, active, () -> {
            model.reasoningStarted(event.assistantMessageId());
            conversation.update(model.message(event.assistantMessageId()));
        });
        case "session.reasoning.delta" -> streaming(event, active, () -> {
            model.reasoningDelta(event.assistantMessageId(), event.delta());
            conversation.scheduleUpdate(model.message(event.assistantMessageId()));
        });
        case "session.reasoning.ended" -> streaming(event, active, () -> {
            model.reasoningEnded(event.assistantMessageId(), event.text());
            conversation.update(model.message(event.assistantMessageId()));
        });
        case "session.tool.input.started" -> streaming(event, active, () -> {
            model.toolInputStarted(event.assistantMessageId(), event.toolId(), event.toolName());
            conversation.update(model.message(event.assistantMessageId()));
        });
        case "session.tool.input.delta" -> streaming(event, active, () -> {
            model.toolInputDelta(event.assistantMessageId(), event.toolId(), event.delta());
            conversation.scheduleUpdate(model.message(event.assistantMessageId()));
        });
        case "session.tool.input.ended" -> streaming(event, active, () -> {
            model.toolInputEnded(event.assistantMessageId(), event.toolId(), event.text());
            conversation.update(model.message(event.assistantMessageId()));
        });
        case "session.tool.called" -> streaming(event, active, () -> {
            model.toolCalled(event.assistantMessageId(), event.toolId(), event.input());
            conversation.update(model.message(event.assistantMessageId()));
        });
        case "session.tool.success" -> streaming(event, active, () -> {
            model.toolSuccess(event.assistantMessageId(), event.toolId(), event.content());
            conversation.update(model.message(event.assistantMessageId()));
        });
        case "session.tool.failed" -> streaming(event, active, () -> {
            model.toolFailed(event.assistantMessageId(), event.toolId(), event.errorText(), event.content());
            conversation.update(model.message(event.assistantMessageId()));
        });
        case "session.message.content.updated" -> {
            if (active) {
                scheduleMessagesRefresh();
            }
        }
        case "session.execution.started" -> {
            if (sessionId != null) {
                busySessions.add(sessionId);
                if (active) {
                    updateBusyUi();
                } else {
                    updateSidebar();
                }
            }
        }
        case "session.execution.succeeded", "session.execution.failed", "session.execution.interrupted" -> {
            if (sessionId != null) {
                busySessions.remove(sessionId);
                if (active) {
                    model.markFinished();
                    updateBusyUi();
                    scheduleMessagesRefresh();
                } else {
                    updateSidebar();
                }
                if ("session.execution.failed".equals(type) && active) {
                    String error = event.errorText();
                    new ARXToast(this).show(ARXToast.Severity.WARNING, "実行に失敗しました",
                            error == null || error.isBlank() ? "OpenCode がエラーを返しました" : error);
                }
                markUnread(sessionId);
                refreshSessionsSoon();
            }
        }
        case "session.idle" -> {
            if (sessionId != null) {
                busySessions.remove(sessionId);
                if (active) {
                    model.markFinished();
                    updateBusyUi();
                    scheduleMessagesRefresh();
                } else {
                    updateSidebar();
                }
                markUnread(sessionId);
            }
        }
        case "permission.asked" -> {
            PermissionRequest request = event.permission();
            if (request != null && request.sessionID() != null) {
                List<PermissionRequest> list = new ArrayList<>(permissionsFor(request.sessionID()));
                list.removeIf(item -> item.id().equals(request.id()));
                list.add(request);
                permissions.put(request.sessionID(), List.copyOf(list));
                if (isActive(request.sessionID())) {
                    conversation.setPermissions(permissionsFor(request.sessionID()));
                }
                markUnread(request.sessionID());
                updateSidebar();
            }
        }
        case "permission.replied" -> {
            if (sessionId != null && event.requestId() != null) {
                removePermission(sessionId, event.requestId());
                if (active) {
                    conversation.setPermissions(permissionsFor(sessionId));
                }
            }
        }
        case "session.created", "session.archived", "session.unarchived", "session.moved" -> refreshSessionsSoon();
        case "session.deleted" -> {
            if (sessionId != null) {
                removeSession(sessionId);
            }
        }
        case "session.renamed" -> {
            if (sessionId != null) {
                updateSessionTitle(sessionId, event.title());
            }
        }
        case "session.model.selected" -> {
            ModelRef ref = event.model();
            if (sessionId != null && ref != null) {
                updateSessionModel(sessionId, ref);
            }
        }
        case "session.agent.selected" -> {
            String agent = event.agent();
            if (sessionId != null && agent != null) {
                updateSessionAgent(sessionId, agent);
            }
        }
        case "session.inbox.enqueued" -> {
            if (active) {
                scheduleMessagesRefresh();
            }
        }
        case "session.inbox.delivered" -> {
            if (sessionId != null) {
                busySessions.add(sessionId);
            }
            if (active) {
                updateBusyUi();
                scheduleMessagesRefresh();
            }
        }
        default -> {
            // Unused event kinds are ignored.
        }
        }
    }

    private void streaming(OpenCodeEvent event, boolean active, Runnable apply) {
        if (!active || event.assistantMessageId() == null) {
            return;
        }
        apply.run();
    }

    private boolean isActive(String sessionId) {
        return sessionId != null && sessionId.equals(activeSessionId);
    }

    private void replaceSession(SessionInfo session) {
        sessionById.put(session.id(), session);
        List<SessionInfo> updated = new ArrayList<>(sessions);
        for (int i = 0; i < updated.size(); i++) {
            if (updated.get(i).id().equals(session.id())) {
                updated.set(i, session);
                break;
            }
        }
        sessions = updated;
    }

    private void updateSession(SessionInfo session) {
        replaceSession(session);
        if (session.id().equals(activeSessionId)) {
            activeSession = session;
        }
    }

    private void updateSessionTitle(String sessionId, String title) {
        SessionInfo session = sessionById.get(sessionId);
        if (session == null) {
            refreshSessionsSoon();
            return;
        }
        if (title != null && !title.equals(session.title())) {
            updateSession(session.withTitle(title));
            updateSidebar();
            updateHeader();
        }
    }

    private void updateSessionModel(String sessionId, ModelRef ref) {
        SessionInfo session = sessionById.get(sessionId);
        if (session == null) {
            refreshSessionsSoon();
            return;
        }
        updateSession(session.withModel(ref));
        if (sessionId.equals(activeSessionId)) {
            updateHeader();
        }
    }

    private void updateSessionAgent(String sessionId, String agent) {
        SessionInfo session = sessionById.get(sessionId);
        if (session == null) {
            refreshSessionsSoon();
            return;
        }
        updateSession(session.withAgent(agent));
        if (sessionId.equals(activeSessionId)) {
            updateHeader();
        }
    }

    // ------------------------------------------------------------------
    // presentation helpers
    // ------------------------------------------------------------------

    private void updateHeader() {
        if (activeSession != null) {
            Path directory = activeSession.directory();
            directoryLabel.setText(directory == null ? currentDirectory().toString() : directory.toString());
            directoryLabel.setToolTipText(directory == null ? null : directory.toString());
        } else {
            Path directory = currentDirectory();
            directoryLabel.setText(directory.toString());
            directoryLabel.setToolTipText(directory.toString());
        }
        syncSelectorsFromSession();
        updateSelectorsEnabled();
    }

    private void updateBusyUi() {
        boolean busy = activeSessionId != null && busySessions.contains(activeSessionId);
        composer.setBusy(busy);
        updateSelectorsEnabled();
        updateSidebar();
    }

    private void updateSelectorsEnabled() {
        boolean busy = activeSessionId != null && busySessions.contains(activeSessionId);
        boolean enabled = activeSessionId != null && activeSession != null && !busy;
        agentBox.setEnabled(enabled);
        modelBox.setEnabled(enabled);
        variantBox.setEnabled(enabled && variantBox.getItemCount() > 0);
    }

    private void updatePlaceholder() {
        if (activeSessionId == null) {
            conversation.setPlaceholder("セッションを選択するか、新しいセッションを作成してください");
        } else {
            conversation.setPlaceholder("メッセージはまだありません。下の入力欄から送信してください。");
        }
    }

    private void updateSidebar() {
        Set<String> wanted = new LinkedHashSet<>();
        for (SessionInfo session : sessions) {
            wanted.add(session.id());
            ARXNavList.Row row = sessionList.row(session.id());
            if (row == null) {
                row = sessionList.add(session.id(), session.displayTitle(), iconFor(session));
            }
            updateRow(row, session);
        }
        for (String key : sessionList.keys()) {
            if (!wanted.contains(key)) {
                sessionList.remove(key);
            }
        }
        sessionList.align(new ArrayList<>(wanted));
        if (activeSessionId != null && sessionList.row(activeSessionId) != null) {
            sessionList.setSelected(activeSessionId);
        }
    }

    private void updateRow(ARXNavList.Row row, SessionInfo session) {
        boolean busy = busySessions.contains(session.id());
        boolean unread = unreadSessions.contains(session.id());
        row.setTitle(session.displayTitle());
        row.setIcon(iconFor(session));
        StringBuilder subtitle = new StringBuilder(relativeTime(session.updated() > 0 ? session.updated() : session.created()));
        if (allDirectories.isSelected() && session.directory() != null) {
            Path name = session.directory().getFileName();
            subtitle.append(" · ").append(name == null ? session.directory().toString() : name.toString());
        }
        row.setSubtitle(subtitle.toString());
        if (busy) {
            row.setTrailing("実行中");
            row.setTitleColor(Theme.ACCENT);
        } else if (unread) {
            row.setTrailing("●");
            row.setTitleColor(Theme.ACCENT);
        } else {
            row.clearTrailing();
            row.setTitleColor(Theme.TEXT);
        }
        String directory = session.directory() == null ? "" : "\n" + session.directory();
        row.setToolTipText((session.title() == null || session.title().isBlank() ? "無題のセッション" : session.title()) + directory);
    }

    private javax.swing.Icon iconFor(SessionInfo session) {
        if (busySessions.contains(session.id())) {
            return Icons.clock(14, Theme.ACCENT);
        }
        return Icons.of("mdi:code-tags", 14, unreadSessions.contains(session.id()) ? Theme.ACCENT : Theme.MUTED);
    }

    private void markUnread(String sessionId) {
        if (sessionId == null || (visible && sessionId.equals(activeSessionId))) {
            return;
        }
        if (unreadSessions.add(sessionId)) {
            refreshUnread();
            updateSidebar();
        }
    }

    private void refreshUnread() {
        boolean unread = !unreadSessions.isEmpty();
        if (unread != lastUnread) {
            lastUnread = unread;
            unreadListener.accept(unread);
        }
    }

    private void reportError(OpenCodeException error) {
        if (error != null && error.isConnectionFailure() && ensureServerStarted()) {
            return;
        }
        String message = error == null ? null : error.getMessage();
        if (message == null || message.isBlank()) {
            message = "OpenCode サーバーでエラーが発生しました";
        }
        showBanner(message);
    }

    private void showBanner(String message) {
        banner.setText(message);
        banner.setVisible(true);
        revalidate();
    }

    private void clearBanner() {
        if (banner.isVisible()) {
            banner.setVisible(false);
        }
    }

    private Path currentDirectory() {
        try {
            Path directory = defaultDirectory.get();
            if (directory != null) {
                return directory.toAbsolutePath().normalize();
            }
        } catch (RuntimeException e) {
            // Fall back to the home folder.
        }
        return Path.of(System.getProperty("user.home")).toAbsolutePath().normalize();
    }

    private static String directoryKey(Path directory) {
        return directory.toAbsolutePath().normalize().toString().toLowerCase(Locale.ROOT);
    }

    private static String relativeTime(long millis) {
        if (millis <= 0) {
            return "";
        }
        long diff = System.currentTimeMillis() - millis;
        if (diff < 0) {
            return "たった今";
        }
        if (diff < 60_000) {
            return "たった今";
        }
        if (diff < 3_600_000) {
            return (diff / 60_000) + "分前";
        }
        if (diff < 86_400_000L) {
            return (diff / 3_600_000) + "時間前";
        }
        if (diff < 7 * 86_400_000L) {
            return (diff / 86_400_000L) + "日前";
        }
        return java.time.format.DateTimeFormatter.ofPattern("yyyy/MM/dd")
                .format(java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()));
    }

    /** One entry of the variant selector; a null variant means the model's default. */
    private record VariantChoice(String label, String variant) {

        @Override
        public String toString() {
            return label;
        }
    }
}
