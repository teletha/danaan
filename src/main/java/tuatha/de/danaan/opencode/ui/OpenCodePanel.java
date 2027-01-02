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

import java.awt.AlphaComposite;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.time.Duration;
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
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import kiss.Disposable;
import laevatain.component.ARXButton;
import laevatain.component.ARXComboBox;
import laevatain.component.ARXContextMenu;
import laevatain.component.ARXFileChooser;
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
import tuatha.de.danaan.opencode.ArtificialAnalysis;
import tuatha.de.danaan.setting.AiEditSettings;
import tuatha.de.danaan.opencode.Attachment;
import tuatha.de.danaan.opencode.ChatMessage;
import tuatha.de.danaan.opencode.ConversationModel;
import tuatha.de.danaan.opencode.FormRequest;
import tuatha.de.danaan.opencode.ModelOption;
import tuatha.de.danaan.opencode.ModelRef;
import tuatha.de.danaan.opencode.OpenCodeClient;
import tuatha.de.danaan.opencode.OpenCodeEvent;
import tuatha.de.danaan.opencode.OpenCodeEvents;
import tuatha.de.danaan.opencode.OpenCodeException;
import tuatha.de.danaan.opencode.OpenCodeServerLauncher;
import tuatha.de.danaan.opencode.OpenCodeSettings;
import tuatha.de.danaan.opencode.OpenCodeUpdates;
import tuatha.de.danaan.opencode.PermissionRequest;
import tuatha.de.danaan.opencode.SessionInfo;
import tuatha.de.danaan.opencode.SessionPage;
import tuatha.de.danaan.opencode.SessionRetention;
import tuatha.de.danaan.opencode.UsageLimits;
import tuatha.de.danaan.setting.ConsoleSettings;
import tuatha.de.danaan.terminal.ui.ConsoleBackgrounds;

/**
 * The OpenCode activity: sessions and conversations over the OpenCode server's HTTP API. It needs
 * no terminal and shares the session store and background service with the TUI.
 */
public final class OpenCodePanel extends JPanel {

    private static final int SESSION_REFRESH_DELAY = 160;

    private static final int SESSION_CLEANUP_DELAY = 2_000;

    private static final int SESSION_CLEANUP_INTERVAL = (int) Duration.ofHours(24).toMillis();

    private static final int MESSAGE_RESYNC_DELAY = 120;

    /** The largest edge kept for the background picture, matching the console canvas. */
    private static final int BACKGROUND_MAX_EDGE = 3840;

    private final Supplier<Path> defaultDirectory;

    private final OpenCodeClient client = new OpenCodeClient();

    private final OpenCodeEvents events = new OpenCodeEvents();

    private final OpenCodeSettings settings = OpenCodeSettings.get();

    private final ConversationModel model = new ConversationModel();

    private final ARXNavList sessionList = new ARXNavList();

    private final ARXSearchField search = new ARXSearchField("タイトル・フォルダを検索", Icons.search(14, Theme.MUTED),
            250);

    private final ARXWrapLabel banner = new ARXWrapLabel();

    private final ARXWrapLabel updateNotice = new ARXWrapLabel();

    private final ARXButton updateButton = new ARXButton("更新する", null, ARXButton.Variant.SECONDARY,
            this::confirmUpdate);

    private final JPanel updateBar = new JPanel(new MigLayout("insets 0, gap 8, fillx", "[grow,fill]8[]"));

    private final ConversationView conversation;

    private final Composer composer;

    private final OpenCodeUsagePanel usagePanel;

    private final Timer sessionRefreshTimer;

    private final Timer messageResyncTimer;

    private final Timer usageRefreshTimer;

    private final Timer sessionCleanupTimer;

    private final Runnable themeListener;

    private boolean themeRegistered;

    private final List<Disposable> backgroundSubscriptions = new ArrayList<>();

    private BufferedImage backgroundImage;

    private String backgroundSource;

    private ConsoleSettings.Fit backgroundFit = ConsoleSettings.Fit.COVER;

    private ConsoleSettings.Position backgroundPosition = ConsoleSettings.Position.CENTER;

    private float backgroundOverlay = 1f;

    private BufferedImage fittedBackground;

    private int fittedWidth;

    private int fittedHeight;

    private List<SessionInfo> sessions = List.of();

    private final Map<String, SessionInfo> sessionById = new LinkedHashMap<>();

    private final Set<String> busySessions = new LinkedHashSet<>();

    private final Set<String> unreadSessions = new HashSet<>();

    private final Set<String> deletingSessions = new HashSet<>();

    private final Map<String, List<PermissionRequest>> permissions = new HashMap<>();

    private final Map<String, List<FormRequest>> forms = new HashMap<>();

    private String activeSessionId;

    private SessionInfo activeSession;

    private String olderCursor;

    private boolean loadingOlder;

    private List<AgentInfo> agents = List.of();

    private List<ModelOption> models = List.of();

    private Map<String, ArtificialAnalysis.Score> modelScores = Map.of();

    private boolean modelScoresRequested;

    private String availableUpdateTarget;

    private AgentInfo selectedAgentOption;

    private ModelOption selectedModelOption;

    private List<VariantChoice> variantChoices = List.of();

    private VariantChoice selectedVariantChoice = new VariantChoice("既定", null);

    private boolean updatingSelectors;

    private boolean sending;

    private boolean initialized;

    private boolean visible;

    private String lastDirectoryKey;

    private int sessionsGeneration;

    private int messagesGeneration;

    private int selectorsGeneration;

    private int usageGeneration;

    private boolean lastUnread;

    private OpenCodeEvents.Status connectionStatus = OpenCodeEvents.Status.DISCONNECTED;

    private final AtomicBoolean startingServer = new AtomicBoolean();

    private final AtomicBoolean sessionCleanupRunning = new AtomicBoolean();

    private volatile long lastSessionCleanup;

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

        ConsoleSettings console = ConsoleSettings.get();
        backgroundSubscriptions.add(console.backgroundImageLight.observe()
                .to(ignored -> SwingUtilities.invokeLater(this::reloadBackground)));
        backgroundSubscriptions.add(console.backgroundImageDark.observe()
                .to(ignored -> SwingUtilities.invokeLater(this::reloadBackground)));
        backgroundSubscriptions.add(console.backgroundOpacityLight.observe()
                .to(ignored -> SwingUtilities.invokeLater(this::applyBackgroundOpacity)));
        backgroundSubscriptions.add(console.backgroundOpacityDark.observe()
                .to(ignored -> SwingUtilities.invokeLater(this::applyBackgroundOpacity)));
        backgroundSubscriptions.add(console.backgroundFitLight.observe()
                .to(ignored -> SwingUtilities.invokeLater(this::applyBackgroundFit)));
        backgroundSubscriptions.add(console.backgroundFitDark.observe()
                .to(ignored -> SwingUtilities.invokeLater(this::applyBackgroundFit)));
        backgroundSubscriptions.add(console.backgroundPositionLight.observe()
                .to(ignored -> SwingUtilities.invokeLater(this::applyBackgroundPosition)));
        backgroundSubscriptions.add(console.backgroundPositionDark.observe()
                .to(ignored -> SwingUtilities.invokeLater(this::applyBackgroundPosition)));
        reloadBackground();
        applyBackgroundOpacity();
        applyBackgroundFit();
        applyBackgroundPosition();

        conversation = new ConversationView(model, new ConversationView.Listener() {
            @Override
            public void replyPermission(PermissionRequest request, String decision) {
                OpenCodePanel.this.replyPermission(request, decision);
            }

            @Override
            public void replyForm(FormRequest request, Map<String, Object> answer) {
                OpenCodePanel.this.replyForm(request, answer);
            }

            @Override
            public void cancelForm(FormRequest request) {
                OpenCodePanel.this.cancelForm(request);
            }
        });
        composer = new Composer(new Composer.Listener() {
            @Override
            public void send(String text, List<Attachment> attachments) {
                submit(text, attachments);
            }

            @Override
            public void stop() {
                stopActive();
            }

            @Override
            public void cycleAgent() {
                OpenCodePanel.this.cycleAgent();
            }

            @Override
            public void openModelPicker() {
                OpenCodePanel.this.openModelPicker();
            }

            @Override
            public void cycleVariant() {
                OpenCodePanel.this.cycleVariant();
            }
        });

        usagePanel = new OpenCodeUsagePanel();

        sessionRefreshTimer = new Timer(SESSION_REFRESH_DELAY, event -> refreshSessions());
        sessionRefreshTimer.setRepeats(false);
        messageResyncTimer = new Timer(MESSAGE_RESYNC_DELAY, event -> loadActiveMessages(false));
        messageResyncTimer.setRepeats(false);
        usageRefreshTimer = new Timer(1500, event -> refreshUsage());
        usageRefreshTimer.setRepeats(false);
        sessionCleanupTimer = new Timer(SESSION_CLEANUP_INTERVAL, event -> requestSessionCleanup());
        sessionCleanupTimer.setInitialDelay(SESSION_CLEANUP_DELAY);
        themeListener = () -> {
            conversation.refreshTheme();
            updateSidebar();
            updateAgentDisplay();
            reloadBackground();
            applyBackgroundOpacity();
            applyBackgroundFit();
            applyBackgroundPosition();
            repaint();
        };

        ARXSplitPane split = new ARXSplitPane(JSplitPane.HORIZONTAL_SPLIT, sidebarPane(), mainPane())
                .lineDivider().background(Theme.BACKGROUND).dividerSize(5).resizeWeight(0.0).continuousLayout(true);
        split.setBorder(BorderFactory.createEmptyBorder());
        split.setOpaque(false);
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
            requestModelScores();
            refreshUpdateStatus();
            sessionCleanupTimer.start();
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
        refreshUsage();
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
        usageRefreshTimer.stop();
        sessionCleanupTimer.stop();
        for (Disposable subscription : backgroundSubscriptions) {
            subscription.dispose();
        }
        backgroundSubscriptions.clear();
    }

    /** Reloads the console picture behind the panel when the active colour scheme or path changes. */
    private void reloadBackground() {
        ConsoleSettings console = ConsoleSettings.get();
        String source = Theme.isDark() ? console.backgroundImageDark.get() : console.backgroundImageLight.get();
        if (Objects.equals(source, backgroundSource)) {
            return;
        }
        backgroundSource = source;
        if (source == null || source.isBlank()) {
            backgroundImage = null;
            fittedBackground = null;
            repaint();
            return;
        }
        ConsoleBackgrounds.loadAsync(source, BACKGROUND_MAX_EDGE, image -> {
            if (!source.equals(backgroundSource)) {
                return;
            }
            backgroundImage = image;
            fittedBackground = null;
            repaint();
        });
    }

    private void applyBackgroundOpacity() {
        backgroundOverlay = ConsoleBackgrounds.overlayAlpha(ConsoleSettings.get().backgroundOpacity(Theme.isDark()));
        repaint();
    }

    private void applyBackgroundFit() {
        backgroundFit = ConsoleSettings.get().backgroundFit(Theme.isDark());
        fittedBackground = null;
        repaint();
    }

    private void applyBackgroundPosition() {
        backgroundPosition = ConsoleSettings.get().backgroundPosition(Theme.isDark());
        fittedBackground = null;
        repaint();
    }

    private BufferedImage fitBackground(int width, int height) {
        BufferedImage source = backgroundImage;
        if (source == null || width <= 0 || height <= 0) {
            return null;
        }
        if (fittedBackground != null && fittedWidth == width && fittedHeight == height) {
            return fittedBackground;
        }
        fittedBackground = backgroundFit == ConsoleSettings.Fit.CONTAIN
                ? ConsoleBackgrounds.contain(source, width, height)
                : ConsoleBackgrounds.cover(source, width, height, backgroundPosition.x(), backgroundPosition.y());
        fittedWidth = width;
        fittedHeight = height;
        return fittedBackground;
    }

    // ------------------------------------------------------------------
    // layout
    // ------------------------------------------------------------------

    private JComponent sidebarPane() {
        sessionList.setOnSelect(this::selectSession);
        sessionList.setMenu(row -> sessionMenu(row.key()));

        search.onQueryChanged(text -> sessionRefreshTimer.restart());

        JPanel controls = new JPanel(new MigLayout("insets 0, gap 6, wrap 1, fillx, hideMode 3"));
        controls.setOpaque(false);
        search.setMinimumSize(new Dimension(0, search.getPreferredSize().height));
        JPanel searchRow = new JPanel(new MigLayout("insets 0, gap 6, fillx", "[grow,fill]6[]"));
        searchRow.setOpaque(false);
        searchRow.add(search, "growx, wmin 0");
        ARXButton addSession = new ARXButton((String) null, Icons.plus(), ARXButton.Variant.SECONDARY,
                this::chooseSessionDirectory);
        addSession.setToolTipText("ディレクトリを選択して新しいセッションを作成");
        searchRow.add(addSession, "shrinkx 0");
        controls.add(searchRow, "growx, wmin 0");

        JScrollPane scroll = sessionList.scrolled();
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Theme.SIDEBAR);

        JPanel panel = new JPanel(new MigLayout("insets 14 12 8 12, gap 0, flowy, fillx, hideMode 3"));
        panel.setOpaque(true);
        panel.setBackground(Theme.SIDEBAR);
        panel.setMinimumSize(new Dimension(Theme.scale(200), 0));
        panel.setPreferredSize(new Dimension(Theme.scale(300), 0));
        panel.add(new ARXSectionHeader("OpenCode", List.of()), "growx");
        panel.add(controls, "growx, gaptop 6, gapbottom 8");
        panel.add(scroll, "grow, push");
        panel.add(usagePanel, "growx, gaptop 8");
        return panel;
    }

    private JComponent mainPane() {
        JPanel pane = new JPanel(new MigLayout("insets 0, gap 0, wrap 1, fill, fillx, hideMode 3")) {
            @Override
            protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
                BufferedImage picture = fitBackground(getWidth(), getHeight());
                float alpha = 1f - backgroundOverlay;
                if (picture == null || alpha <= 0f) {
                    return;
                }
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setComposite(AlphaComposite.SrcOver.derive(alpha));
                    g.drawImage(picture, 0, 0, null);
                } finally {
                    g.dispose();
                }
            }
        };
        pane.setOpaque(true);
        pane.setBackground(Theme.BACKGROUND);

        banner.setOpaque(true);
        banner.setForeground(Theme.DANGER);
        banner.setBackground(Theme.mix(Theme.BACKGROUND, Theme.DANGER, 0.14));
        banner.setBorder(BorderFactory.createEmptyBorder(8, 18, 8, 18));
        banner.font(Theme.font(Font.PLAIN, 12));
        banner.setVisible(false);
        pane.add(banner, "growx, wmin 0, hidemode 3");

        updateNotice.setOpaque(false);
        updateNotice.setForeground(Theme.GOLD);
        updateNotice.font(Theme.font(Font.PLAIN, 12));
        updateButton.setFont(Theme.font(Font.BOLD, 11));
        updateButton.setToolTipText("OpenCode を最新版に更新してサーバーを再起動");
        updateBar.setOpaque(true);
        updateBar.setBackground(Theme.mix(Theme.BACKGROUND, Theme.GOLD, 0.14));
        updateBar.setBorder(BorderFactory.createEmptyBorder(6, 18, 6, 18));
        updateBar.add(updateNotice, "growx, wmin 0, aligny center");
        updateBar.add(updateButton, "shrinkx 0, aligny center");
        updateBar.setVisible(false);
        pane.add(updateBar, "growx, wmin 0, hidemode 3");

        pane.add(conversation, "grow, push");
        pane.add(composer, "growx, wmin 0");
        return pane;
    }

    // ------------------------------------------------------------------
    // selectors
    // ------------------------------------------------------------------

    private void cycleAgent() {
        if (activeSessionId == null || activeSession == null || agents.isEmpty()) {
            return;
        }
        AgentInfo current = selectedAgentOption != null ? selectedAgentOption : findAgent(activeSession.agent());
        int index = -1;
        if (current != null && current.id() != null) {
            for (int i = 0; i < agents.size(); i++) {
                AgentInfo candidate = agents.get(i);
                if (candidate != null && current.id().equals(candidate.id())) {
                    index = i;
                    break;
                }
            }
        }
        AgentInfo next = agents.get((index + 1) % agents.size());
        if (next == null || next.id() == null) {
            return;
        }
        if (current != null && current.id() != null && current.id().equals(next.id())) {
            return;
        }
        selectedAgentOption = next;
        updateAgentDisplay();
        changeAgent(next);
    }

    private void updateAgentDisplay() {
        boolean enabled = activeSessionId != null && activeSession != null && !agents.isEmpty();
        composer.setAgent(selectedAgentOption == null ? null : selectedAgentOption.id(),
                selectedAgentOption == null ? null : selectedAgentOption.toString(), enabled);
    }

    private void openModelPicker() {
        List<ModelOption> available = models;
        if (models.isEmpty() && selectedModelOption != null) {
            available = List.of(selectedModelOption);
        }
        ModelPickerDialog.show(this, available, modelScores, selectedModelOption, this::chooseModel);
    }

    private void confirmUpdate() {
        String latest = availableUpdateTarget;
        if (latest == null || latest.isBlank()) {
            return;
        }
        int choice = JOptionPane.showConfirmDialog(this,
                "OpenCode を " + latest + " に更新し、共有サーバーを再起動しますか？\n実行中のセッションは中断される可能性があります。",
                "OpenCode の更新", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (choice == JOptionPane.YES_OPTION) {
            performUpdate(latest);
        }
    }

    private void performUpdate(String target) {
        updateButton.setEnabled(false);
        updateButton.setText("更新中…");
        updateNotice.setText("OpenCode を " + target + " に更新しています…");
        revalidate();
        Thread.ofVirtual().name("danaan-opencode-upgrade").start(() -> {
            OpenCodeServerLauncher.Result result = OpenCodeServerLauncher.upgrade(AiEditSettings.get().command.get(),
                    target);
            SwingUtilities.invokeLater(() -> {
                if (closed) {
                    return;
                }
                if (result.success()) {
                    availableUpdateTarget = null;
                    client.refreshService();
                    updateBar.setVisible(false);
                    new ARXToast(this).show(ARXToast.Severity.INFO, "OpenCode を更新しました", "バージョン " + target);
                    if (initialized) {
                        refreshAll();
                    }
                } else {
                    updateButton.setEnabled(true);
                    updateButton.setText("更新する");
                    updateNotice.setText("OpenCode の更新に失敗しました: " + result.detail());
                    revalidate();
                }
            });
        });
    }

    /** Checks the running OpenCode server version against the latest npm CLI release. */
    private void refreshUpdateStatus() {
        if (closed) {
            return;
        }
        Thread.ofVirtual().name("danaan-opencode-update").start(() -> {
            try {
                String running = client.serverVersion();
                if (running == null || running.isBlank()) {
                    return;
                }
                OpenCodeUpdates.Result result = OpenCodeUpdates.check(running);
                SwingUtilities.invokeLater(() -> {
                    if (closed) {
                        return;
                    }
                    if (result.available()) {
                        availableUpdateTarget = result.latest();
                        updateNotice.setText("OpenCode の更新があります: " + result.latest() + "（現在 " + result.running()
                                + "）");
                        updateButton.setEnabled(true);
                        updateButton.setText("更新する");
                        updateBar.setVisible(true);
                        revalidate();
                    } else {
                        availableUpdateTarget = null;
                        updateBar.setVisible(false);
                        revalidate();
                    }
                });
            } catch (OpenCodeException ignored) {
                // The server may still be starting; the next connection retries this check.
            }
        });
    }

    /** Loads Artificial Analysis scores once in the background; the picker shows them when ready. */
    private void requestModelScores() {
        if (modelScoresRequested) {
            return;
        }
        modelScoresRequested = true;
        Thread.ofVirtual().name("danaan-artificial-analysis").start(() -> {
            Map<String, ArtificialAnalysis.Score> loaded = ArtificialAnalysis.scores();
            if (!loaded.isEmpty()) {
                SwingUtilities.invokeLater(() -> modelScores = loaded);
            }
        });
    }

    private void chooseModel(ModelOption model) {
        if (model == null || activeSessionId == null || sameModel(model, selectedModelOption)) {
            return;
        }
        selectedModelOption = model;
        updateModelButton();
        populateVariants(model, null);
        changeModel(model, null);
    }

    private static boolean sameModel(ModelOption first, ModelOption second) {
        return first != null && second != null && first.providerID().equals(second.providerID())
                && first.modelID().equals(second.modelID());
    }

    private void cycleVariant() {
        if (activeSessionId == null || activeSession == null || selectedModelOption == null
                || variantChoices.size() <= 1) {
            return;
        }
        int index = variantChoices.indexOf(selectedVariantChoice);
        VariantChoice next = variantChoices.get((index + 1) % variantChoices.size());
        selectedVariantChoice = next;
        updateVariantDisplay();
        changeModel(selectedModelOption, next.variant());
    }

    private void updateVariantDisplay() {
        boolean active = activeSessionId != null && activeSession != null;
        boolean enabled = active && selectedModelOption != null && variantChoices.size() > 1;
        String label = selectedVariantChoice == null ? "既定" : selectedVariantChoice.label();
        if (label == null || label.isBlank()) {
            label = "既定";
        }
        String tooltip = enabled ? "思考レベル: " + label + " (クリックで切り替え)"
                : !active ? "セッションを選択すると思考レベルを切り替えられます" : "思考レベル: " + label;
        composer.setVariant(label, tooltip, enabled);
    }

    private ModelOption selectedModelOption() {
        return selectedModelOption;
    }

    private void updateModelButton() {
        ModelOption model = selectedModelOption;
        boolean enabled = activeSessionId != null && activeSession != null;
        if (model == null) {
            composer.setModel(null, null, enabled);
        } else {
            composer.setModel(model.displayName(),
                    model.label() + (enabled ? "\nクリックしてモデルを選択" : "\nセッションを選択するとモデルを切り替えられます"),
                    enabled);
        }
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
                Set<String> availableProviders = null;
                try {
                    availableProviders = client.enabledProviders(directory);
                } catch (OpenCodeException e) {
                    // Older servers may not expose provider activation; fall back to integrations.
                    try {
                        availableProviders = client.connectedProviders(directory);
                    } catch (OpenCodeException ignored) {
                        // Older servers may not expose integrations either; keep the model list unfiltered.
                    }
                }
                Set<String> available = availableProviders;
                loadedModels.removeIf(model -> !model.usable()
                        || available != null && !available.contains(model.providerID()));
                loadedModels.sort(Comparator.comparing(ModelOption::label, String.CASE_INSENSITIVE_ORDER));
                SwingUtilities.invokeLater(() -> {
                    if (generation != selectorsGeneration) {
                        return;
                    }
                    agents = loadedAgents;
                    models = loadedModels;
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
                selectedAgentOption = null;
                updateAgentDisplay();
                selectedModelOption = null;
                updateModelButton();
                populateVariants(null, null);
                return;
            }
            String agentId = activeSession.agent();
            if (agentId != null && !agentId.isBlank()) {
                AgentInfo agent = findAgent(agentId);
                if (agent == null) {
                    agent = new AgentInfo(agentId, agentId, null, null, false, null);
                }
                selectedAgentOption = agent;
            } else {
                selectedAgentOption = null;
            }
            updateAgentDisplay();
            ModelRef ref = activeSession.model();
            if (ref != null) {
                ModelOption option = findModel(ref);
                if (option == null) {
                    option = new ModelOption(ref.id(), ref.providerID(), ref.id(), List.of());
                }
                selectedModelOption = option;
                updateModelButton();
                populateVariants(option, ref.normalizedVariant());
            } else {
                selectedModelOption = null;
                updateModelButton();
                populateVariants(null, null);
            }
        } finally {
            updatingSelectors = false;
        }
    }

    private AgentInfo findAgent(String id) {
        for (AgentInfo agent : agents) {
            if (agent != null && id != null && id.equals(agent.id())) {
                return agent;
            }
        }
        return null;
    }

    private ModelOption findModel(ModelRef ref) {
        for (ModelOption option : models) {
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
            if (model == null) {
                variantChoices = List.of();
                selectedVariantChoice = new VariantChoice("既定", null);
                updateVariantDisplay();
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
            variantChoices = List.copyOf(choices);
            selectedVariantChoice = chosen;
            updateVariantDisplay();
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
        refreshUsage();
        requestSessionCleanup();
        if (activeSessionId != null) {
            loadActiveMessages(false);
            loadActivePermissions();
            loadActiveForms();
        }
    }

    private void refreshSessionsSoon() {
        if (sessionRefreshTimer.isRunning()) {
            sessionRefreshTimer.restart();
        } else {
            sessionRefreshTimer.start();
        }
    }

    private void refreshUsageSoon() {
        if (!closed) {
            usageRefreshTimer.restart();
        }
    }

    private void refreshUsage() {
        Path directory = currentDirectory();
        int generation = ++usageGeneration;
        usagePanel.setLoading();
        Thread.ofVirtual().name("danaan-opencode-usage").start(() -> {
            try {
                UsageLimits limits = client.usageLimits(directory);
                SwingUtilities.invokeLater(() -> {
                    if (generation == usageGeneration && !closed) {
                        usagePanel.setLimits(limits);
                    }
                });
            } catch (OpenCodeException e) {
                SwingUtilities.invokeLater(() -> {
                    if (generation == usageGeneration && !closed) {
                        usagePanel.setError(e.getMessage());
                    }
                });
            }
        });
    }

    private void scheduleMessagesRefresh() {
        if (activeSessionId == null) {
            return;
        }
        messageResyncTimer.restart();
    }

    /** Removes sessions older than the retention window, at startup, on reconnect and once a day. */
    private void requestSessionCleanup() {
        if (closed || System.currentTimeMillis() - lastSessionCleanup < SESSION_CLEANUP_INTERVAL) {
            return;
        }
        if (!sessionCleanupRunning.compareAndSet(false, true)) {
            return;
        }
        long startedAt = System.currentTimeMillis();
        int retentionDays = Math.max(1, settings.sessionRetentionDays.getAsInt());
        Thread.ofVirtual().name("danaan-opencode-cleanup").start(() -> {
            List<String> removed = new ArrayList<>();
            boolean completed = false;
            try {
                List<SessionInfo> all = client.allSessions();
                Set<String> active = Set.of();
                try {
                    active = client.activeSessions();
                } catch (OpenCodeException ignored) {
                    // Expired sessions should not be running; rely on the timestamp check.
                }
                long now = System.currentTimeMillis();
                for (SessionInfo session : all) {
                    if (!SessionRetention.isExpired(session, now, retentionDays) || active.contains(session.id())) {
                        continue;
                    }
                    try {
                        client.deleteSession(session.id());
                        removed.add(session.id());
                    } catch (OpenCodeException e) {
                        if (e.status() == 404) {
                            removed.add(session.id());
                        } else if (e.isConnectionFailure()) {
                            throw e;
                        }
                    }
                }
                completed = true;
            } catch (OpenCodeException e) {
                // Retry on the next connection or timer tick.
            } finally {
                List<String> deleted = List.copyOf(removed);
                if (completed) {
                    lastSessionCleanup = startedAt;
                }
                sessionCleanupRunning.set(false);
                if (!deleted.isEmpty()) {
                    SwingUtilities.invokeLater(() -> {
                        if (!closed) {
                            removeSessions(deleted);
                        }
                    });
                }
            }
        });
    }

    private void refreshSessions() {
        int generation = ++sessionsGeneration;
        String query = search.query();
        String needle = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        Thread.ofVirtual().name("danaan-opencode-sessions").start(() -> {
            try {
                List<SessionInfo> list = client.sessions(null, null);
                if (!needle.isEmpty()) {
                    list.removeIf(session -> !matchesSession(session, needle));
                }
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
        lastDirectoryKey = directoryKey(current);

        boolean needChoose = activeSessionId == null;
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

    private static boolean matchesSession(SessionInfo session, String needle) {
        if (session == null || needle == null || needle.isEmpty()) {
            return true;
        }
        if (session.displayTitle().toLowerCase(Locale.ROOT).contains(needle)) {
            return true;
        }
        Path directory = session.directory();
        if (directory == null) {
            return false;
        }
        if (directory.toString().toLowerCase(Locale.ROOT).contains(needle)) {
            return true;
        }
        Path fileName = directory.getFileName();
        return fileName != null && fileName.toString().toLowerCase(Locale.ROOT).contains(needle);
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
        conversation.setForms(formsFor(id));
        updatePlaceholder();
        conversation.reload();
        updateHeader();
        updateBusyUi();
        updateSidebar();
        loadActiveMessages(true);
        loadActivePermissions();
        loadActiveForms();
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
        conversation.setForms(List.of());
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
                        conversation.setForms(formsFor(sessionId));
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

    private void loadActiveForms() {
        String sessionId = activeSessionId;
        if (sessionId == null) {
            return;
        }
        Thread.ofVirtual().name("danaan-opencode-forms").start(() -> {
            try {
                List<FormRequest> list = client.forms(sessionId);
                SwingUtilities.invokeLater(() -> {
                    if (!sessionId.equals(activeSessionId)) {
                        return;
                    }
                    forms.put(sessionId, list);
                    conversation.setForms(list);
                });
            } catch (OpenCodeException e) {
                // Forms are refreshed on reconnect and by live events.
            }
        });
    }

    private void chooseSessionDirectory() {
        Path start = currentDirectory();
        ARXFileChooser chooser = new ARXFileChooser("opencodeSessionDirectory", start.toFile());
        chooser.setFileSelectionMode(ARXFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle("セッションを作成するフォルダを選択");
        if (chooser.showOpenDialog(this) == ARXFileChooser.APPROVE_OPTION) {
            var selected = chooser.getSelectedFile();
            if (selected != null && selected.isDirectory()) {
                newSessionIn(selected.toPath());
            }
        }
    }

    /** Creates a new session directly in the requested directory. */
    private void newSessionIn(Path directory) {
        Path target = directory == null ? currentDirectory()
                : directory.toAbsolutePath().normalize();
        Thread.ofVirtual().name("danaan-opencode-create").start(() -> {
            try {
                SessionInfo created = createSession(target);
                SwingUtilities.invokeLater(() -> {
                    onSessionCreated(created);
                    composer.focusInput();
                });
            } catch (OpenCodeException e) {
                SwingUtilities.invokeLater(() -> reportError(e));
            }
        });
    }

    private SessionInfo createSession(Path directory) throws OpenCodeException {
        String agent = defaultAgentId(directory);
        ModelRef model = defaultModelRef(directory, agent);
        SessionInfo created = client.createSession(directory, agent, model);
        if (created.directory() == null && directory != null) {
            created = created.withDirectory(directory);
        }
        if ((created.agent() == null || created.agent().isBlank()) && agent != null) {
            created = created.withAgent(agent);
        }
        if (created.model() == null && model != null) {
            created = created.withModel(model);
        }
        return created;
    }

    /** Inherits the active session's agent, otherwise falls back to Build or the first primary agent. */
    private String defaultAgentId(Path directory) throws OpenCodeException {
        if (activeSession != null && activeSession.agent() != null && !activeSession.agent().isBlank()) {
            return activeSession.agent();
        }
        if (selectedAgentOption != null && selectedAgentOption.id() != null
                && !selectedAgentOption.id().isBlank()) {
            return selectedAgentOption.id();
        }
        List<AgentInfo> candidates = agents;
        if (candidates.isEmpty()) {
            candidates = new ArrayList<>();
            for (AgentInfo candidate : client.agents(directory)) {
                if (candidate.selectable()) {
                    candidates.add(candidate);
                }
            }
        }
        for (AgentInfo candidate : candidates) {
            if ("build".equals(candidate.id())) {
                return candidate.id();
            }
        }
        return candidates.isEmpty() ? null : candidates.get(0).id();
    }

    /** Inherits the active session's model, otherwise falls back to the first available model. */
    private ModelRef defaultModelRef(Path directory, String agentId) throws OpenCodeException {
        if (activeSession != null && activeSession.model() != null) {
            return activeSession.model();
        }
        if (selectedModelOption != null) {
            return selectedModelOption.ref(null);
        }
        if (agentId != null) {
            for (AgentInfo candidate : agents) {
                if (agentId.equals(candidate.id()) && candidate.model() != null) {
                    return candidate.model();
                }
            }
        }
        if (!models.isEmpty()) {
            return models.get(0).ref(null);
        }
        for (ModelOption candidate : client.models(directory)) {
            if (candidate.usable()) {
                return candidate.ref(null);
            }
        }
        return null;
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
                    SessionInfo created = createSession(directory);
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
        ChatMessage optimistic = null;
        if (sessionId.equals(activeSessionId)) {
            optimistic = model.optimisticUser(text, attachments);
            conversation.revealLatest();
            composer.clearInput();
            composer.focusInput();
        }
        ChatMessage pending = optimistic;
        Thread.ofVirtual().name("danaan-opencode-prompt").start(() -> {
            try {
                client.prompt(sessionId, text, attachments);
                SwingUtilities.invokeLater(() -> {
                    sending = false;
                    composer.setSending(false);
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
                    if (pending != null && sessionId.equals(activeSessionId)) {
                        model.remove(pending);
                        conversation.sync();
                        composer.restoreInput(text, attachments);
                    }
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

    private void replyForm(FormRequest request, Map<String, Object> answer) {
        String sessionId = request.sessionID() != null && !request.sessionID().isBlank() ? request.sessionID()
                : activeSessionId;
        if (sessionId == null) {
            return;
        }
        Thread.ofVirtual().name("danaan-opencode-form").start(() -> {
            try {
                client.replyForm(sessionId, request.id(), answer);
                SwingUtilities.invokeLater(() -> {
                    removeForm(sessionId, request.id());
                    if (sessionId.equals(activeSessionId)) {
                        conversation.setForms(formsFor(sessionId));
                    }
                    refreshSessionsSoon();
                });
            } catch (OpenCodeException e) {
                SwingUtilities.invokeLater(() -> {
                    reportError(e);
                    if (sessionId.equals(activeSessionId)) {
                        loadActiveForms();
                    }
                });
            }
        });
    }

    private void cancelForm(FormRequest request) {
        String sessionId = request.sessionID() != null && !request.sessionID().isBlank() ? request.sessionID()
                : activeSessionId;
        if (sessionId == null) {
            return;
        }
        Thread.ofVirtual().name("danaan-opencode-form-cancel").start(() -> {
            try {
                client.cancelForm(sessionId, request.id(), "ユーザーが回答をキャンセルしました");
                SwingUtilities.invokeLater(() -> {
                    removeForm(sessionId, request.id());
                    if (sessionId.equals(activeSessionId)) {
                        conversation.setForms(formsFor(sessionId));
                    }
                    refreshSessionsSoon();
                });
            } catch (OpenCodeException e) {
                SwingUtilities.invokeLater(() -> {
                    reportError(e);
                    if (sessionId.equals(activeSessionId)) {
                        loadActiveForms();
                    }
                });
            }
        });
    }

    private void addForm(FormRequest request) {
        String sessionId = request.sessionID();
        List<FormRequest> list = new ArrayList<>(formsFor(sessionId));
        list.removeIf(item -> item.id().equals(request.id()));
        list.add(request);
        forms.put(sessionId, List.copyOf(list));
    }

    private void removeForm(String sessionId, String formId) {
        List<FormRequest> list = forms.get(sessionId);
        if (list == null) {
            return;
        }
        List<FormRequest> remaining = new ArrayList<>(list);
        remaining.removeIf(item -> item.id().equals(formId));
        forms.put(sessionId, List.copyOf(remaining));
    }

    private List<FormRequest> formsFor(String sessionId) {
        return forms.getOrDefault(sessionId, List.of());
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
        deleteSessionNow(session);
    }

    /** Deletes a session without asking, used by the middle-click shortcut on a sidebar row. */
    private void deleteSessionNow(SessionInfo session) {
        if (session == null || !deletingSessions.add(session.id())) {
            return;
        }
        Thread.ofVirtual().name("danaan-opencode-delete").start(() -> {
            try {
                client.deleteSession(session.id());
                SwingUtilities.invokeLater(() -> {
                    deletingSessions.remove(session.id());
                    removeSession(session.id());
                });
            } catch (OpenCodeException e) {
                SwingUtilities.invokeLater(() -> {
                    deletingSessions.remove(session.id());
                    reportError(e);
                });
            }
        });
    }

    private void removeSession(String sessionId) {
        removeSessions(List.of(sessionId));
    }

    private void removeSessions(List<String> sessionIds) {
        if (sessionIds == null || sessionIds.isEmpty()) {
            return;
        }
        Set<String> removed = new HashSet<>(sessionIds);
        List<SessionInfo> updated = new ArrayList<>(sessions);
        updated.removeIf(item -> removed.contains(item.id()));
        sessions = updated;
        for (String sessionId : removed) {
            sessionById.remove(sessionId);
            busySessions.remove(sessionId);
            unreadSessions.remove(sessionId);
            deletingSessions.remove(sessionId);
            permissions.remove(sessionId);
            forms.remove(sessionId);
        }
        if (activeSessionId != null && removed.contains(activeSessionId)) {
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
                Path directory = session.directory() == null ? currentDirectory() : session.directory();
                menu.menu("このディレクトリで新しいセッション", Icons.plus())
                        .action(() -> newSessionIn(directory));
                menu.separator();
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
            refreshUpdateStatus();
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
                refreshUsageSoon();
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
                refreshUsageSoon();
            }
        }
        case "session.usage.recorded", "session.usage.updated" -> refreshUsageSoon();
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
        case "form.created", "session.form.created" -> {
            FormRequest request = event.form();
            if (request != null && !request.sessionID().isBlank()) {
                addForm(request);
                if (isActive(request.sessionID())) {
                    conversation.setForms(formsFor(request.sessionID()));
                }
                markUnread(request.sessionID());
                updateSidebar();
            }
        }
        case "form.replied", "form.cancelled", "session.form.replied", "session.form.cancelled" -> {
            if (sessionId != null && event.formId() != null) {
                removeForm(sessionId, event.formId());
                if (active) {
                    conversation.setForms(formsFor(sessionId));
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
        Path directory = activeSession != null && activeSession.directory() != null ? activeSession.directory()
                : currentDirectory();
        composer.setPlaceholder(directory + " でメッセージを送信…");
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
        updateAgentDisplay();
        updateModelButton();
        updateVariantDisplay();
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
                row.addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseClicked(MouseEvent event) {
                        if (SwingUtilities.isMiddleMouseButton(event)) {
                            deleteSessionNow(sessionById.get(session.id()));
                        }
                    }
                });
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
        if (session.directory() != null) {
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
        row.setToolTipText((String) null);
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
