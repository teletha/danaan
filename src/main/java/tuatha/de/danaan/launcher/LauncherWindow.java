/*
 * Copyright (C) 2026 The DANAAN Development Team
 * Copyright (C) 2026 The DIANA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.launcher;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsDevice.WindowTranslucency;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JViewport;
import javax.swing.KeyStroke;
import javax.swing.LayoutFocusTraversalPolicy;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileSystemView;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.util.Animator;
import com.formdev.flatlaf.util.CubicBezierEasing;
import com.formdev.flatlaf.util.UIScale;
import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.DWORD;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinDef.LPARAM;
import com.sun.jna.platform.win32.WinDef.WORD;
import com.sun.jna.platform.win32.WinDef.WPARAM;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.platform.win32.WinUser.INPUT;
import com.sun.jna.platform.win32.WinUser.KEYBDINPUT;
import com.sun.jna.win32.StdCallLibrary;

import kiss.Disposable;
import kiss.I;
import laevatain.component.ARXTextField;
import laevatain.preference.Icons;
import laevatain.preference.Preferences;
import laevatain.preference.Theme;
import laevatain.util.OpaquePainting;
import tuatha.de.danaan.Toybox;
import tuatha.de.danaan.file.WindowsDisplayMode;
import tuatha.de.danaan.file.WindowsShellExecute;
import tuatha.de.danaan.setting.FavoriteFolders;
import tuatha.de.danaan.setting.LauncherSettings;
import tuatha.de.danaan.util.Translations;

/** Diana's keyboard-driven application launcher, owned by ToyBox's application lifecycle. */
public final class LauncherWindow extends JFrame implements AutoCloseable {

    private enum Command {
        AMAZON("a", "Search for products on Amazon", "Amazon", "https://www.amazon.co.jp/s?k="),
        CONFIG("config", "Open launcher settings"),
        CONSOLE("console", "Open the console"),
        DISPLAY_TOGGLE("dd", "Toggle display mode"),
        EXIT("exit", "Quit ToyBox"),
        CHANGE_DIRECTORY("cd", "Open a favorite by its number (0–9)"),
        FILE("file", "Open the file manager"),
        GOOGLE("g", "Search the web with Google", "Google", "https://www.google.co.jp/search?q="),
        IMAGE("image", "Open the media viewer"),
        MEDIA("media", "Open the photo library"),
        RESTART("restart", "Restart the application"),
        SCAN("scan", "Rescan applications"),
        VIDEO("video", "Open the media viewer with the video filter applied");

        private final String text;
        private final String description;
        private final String site;
        private final String url;

        Command(String text, String description) {
            this(text, description, "", "");
        }

        Command(String text, String description, String site, String url) {
            this.text = text;
            this.description = description;
            this.site = site;
            this.url = url;
        }

        private String slashForm() {
            return text.startsWith("/") ? text : "/" + text;
        }

        @Override
        public String toString() {
            return text;
        }
    }

    private record WebSearch(Command command, String query) {
        private String url() {
            return command.url + URLEncoder.encode(query, StandardCharsets.UTF_8);
        }

        @Override
        public String toString() {
            return command.text + " — " + Translations.text("Search {0} for {1}", command.site, query);
        }
    }

    private record FavoriteJump(int slot) {
        @Override
        public String toString() {
            return Command.CHANGE_DIRECTORY.text + " " + slot + " — " + Translations.text("Open favorite slot " + slot);
        }
    }

    /** A favourite folder found through its launcher alias. */
    private record FavoriteResult(Path path, String alias) {
        private String label(boolean fullPath) {
            String name = fullPath || path.getFileName() == null ? path.toString() : path.getFileName().toString();
            return alias + " — " + name;
        }
    }

    @FunctionalInterface
    private interface LaunchAction {
        void run() throws IOException;
    }

    private static final Pattern COMMAND_SEPARATOR = Pattern.compile("\\p{javaWhitespace}+");

    private static final int SEARCH_ICON_PADDING = 4;

    private static final int SLIDE_DISTANCE = 16;

    private static final int SHOW_DURATION = 180;

    private static final int HIDE_DURATION = 130;

    private static final Icon EMPTY_ICON = new ImageIcon(new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB));

    private static final Icon COMMAND_ICON = Icons.of("mdi:console", 16, Theme.MUTED);

    private final ARXTextField input = new ARXTextField();

    private final DefaultListModel<Object> matches = new DefaultListModel<>();

    private final JList<Object> results = new JList<>(matches);

    private final JScrollPane scroll = new JScrollPane(results);

    private final JLabel status = new JLabel();

    private final Timer activationRetry = new Timer(25, event -> activate());

    private final Map<Path, Icon> icons = new ConcurrentHashMap<>();

    private final ExecutorService iconLoader = worker("danaan-launcher-icons");

    private final ExecutorService launches = worker("danaan-launcher-open");

    private final LauncherSettings settings = LauncherSettings.get();

    private final LaunchHistory history;

    private final ApplicationIndex index;

    private final GlobalHotkey hotkey;

    private final Path hotkeyMemory;

    private final Disposable settingsChanges;

    private final Disposable locationChanges;

    private final Consumer<String> openPane;

    private final Consumer<Path> openFavorite;

    private final Runnable exit;

    private boolean hotkeyAvailable = true;

    private boolean launching;

    private boolean closed;

    private final Runnable themeListener = () -> SwingUtilities.invokeLater(() -> {
        if (!closed) {
            applySettings();
        }
    });

    private long activationDeadline;

    private boolean altSent;

    private boolean focusedSinceShow;

    /** Whether the next input focus gain should still reset the IME to off for this showing. */
    private boolean imeResetPending;

    /** The requested visibility; the native window stays visible until the exit animation ends. */
    private boolean showing;

    private Point restingLocation;

    private float reveal;

    private Animator visibilityAnimation;

    private int presentation;

    public static boolean supported() {
        return Platform.isWindows();
    }

    public LauncherWindow(Consumer<String> openPane, Consumer<Path> openFavorite, Runnable exit) {
        super(Translations.text("Launcher"));
        this.openPane = openPane;
        this.openFavorite = openFavorite;
        this.exit = exit;
        Path data = Preferences.directory().resolve("launcher");
        hotkeyMemory = data.resolve("hotkey-effective.txt");
        Path legacy = LauncherSettings.dianaDirectory();
        history = new LaunchHistory(data.resolve("history.txt"), legacy.resolve("history.txt"));
        index = new ApplicationIndex(data.resolve("apps.txt"), legacy.resolve("apps.txt"), settings::locations, history);

        setUndecorated(true);
        setAlwaysOnTop(true);
        setType(Type.UTILITY);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        if (getGraphicsConfiguration().getDevice().isWindowTranslucencySupported(WindowTranslucency.PERPIXEL_TRANSLUCENT)) {
            setBackground(new Color(0, 0, 0, 0));
        }
        getRootPane().setOpaque(false);
        getLayeredPane().setOpaque(false);
        setFocusTraversalPolicy(new LayoutFocusTraversalPolicy() {
            @Override
            public Component getDefaultComponent(Container container) {
                return input;
            }
        });
        input.getAccessibleContext().setAccessibleName(Translations.text("Launcher"));
        input.putClientProperty(FlatClientProperties.TEXT_FIELD_LEADING_ICON, searchIcon());
        input.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, Translations.text("Search applications or enter a command"));
        input.addActionListener(event -> execute());
        input.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                refresh(false);
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                refresh(false);
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                refresh(false);
            }
        });
        bind("UP", () -> moveSelection(-1));
        bind("DOWN", () -> moveSelection(1));
        bind("ESCAPE", this::hideLauncher);
        input.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.VK_BACK_SPACE && input.getDocument().getLength() == 0) {
                    event.consume();
                }
                // IME hotkeys (conversion, kana, …) are left alone: the launcher only starts with
                // the IME off, and the user may reopen it explicitly while it stays open.
            }
        });
        input.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent event) {
                resetImeOnOpen();
            }
        });
        WindowAdapter windowEvents = new WindowAdapter() {
            @Override
            public void windowGainedFocus(WindowEvent event) {
                if (showing) {
                    focusedSinceShow = true;
                    input.requestFocusInWindow();
                }
            }

            @Override
            public void windowLostFocus(WindowEvent event) {
                // An earlier hide can still have a focus-loss event queued when we reopen.
                if (focusedSinceShow) {
                    hideLauncher();
                }
            }

            @Override
            public void windowClosing(WindowEvent event) {
                hideLauncher();
            }
        };
        addWindowFocusListener(windowEvents);
        addWindowListener(windowEvents);

        results.setFocusable(false);
        results.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        results.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int row, boolean selected, boolean focused) {
                super.getListCellRendererComponent(list, value, row, selected, focused);
                putClientProperty("html.disable", true);
                if (value instanceof Path path) {
                    setText(settings.showFullPath.get() ? path.toString() : path.getFileName().toString());
                    setIcon(icon(path));
                } else if (value instanceof Command command) {
                    setText(command.text + " — " + Translations.text(command.description));
                    setIcon(COMMAND_ICON);
                } else if (value instanceof FavoriteResult favorite) {
                    setText(favorite.label(settings.showFullPath.get()));
                    setIcon(icon(favorite.path()));
                } else if (value instanceof WebSearch || value instanceof FavoriteJump) {
                    setIcon(COMMAND_ICON);
                }
                return this;
            }
        });
        results.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                int row = results.locationToIndex(event.getPoint());
                if (SwingUtilities.isLeftMouseButton(event) && event.getClickCount() == 2 && row >= 0
                        && results.getCellBounds(row, row).contains(event.getPoint())) {
                    execute();
                }
            }
        });

        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        if (!isOpaque()) {
            // Viewport blitting can paint newly exposed rows without going through the RGB backing.
            scroll.getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        }
        scroll.setVisible(false);
        status.putClientProperty("html.disable", true);
        status.setOpaque(true);
        status.setBackground(Theme.SURFACE);
        status.setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 6));
        status.setVisible(false);
        JPanel content = new ContentPanel();
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        content.add(input, BorderLayout.NORTH);
        content.add(scroll, BorderLayout.CENTER);
        content.add(status, BorderLayout.SOUTH);
        setContentPane(content);

        applySettings();
        launches.execute(() -> {
            history.load();
            SwingUtilities.invokeLater(() -> refresh(true));
        });
        index.start(() -> refresh(true));
        GlobalHotkey.Binding requested = requestedHotkey();
        GlobalHotkey.Binding restored = requested == null ? null : rememberedHotkey(hotkeyMemory);
        hotkey = new GlobalHotkey(() -> SwingUtilities.invokeLater(this::toggle),
                available -> SwingUtilities.invokeLater(() -> {
                    hotkeyAvailable = available;
                    LauncherSettings.GLOBAL_HOTKEY_AVAILABLE.set(available);
                }), binding -> SwingUtilities.invokeLater(() -> rememberHotkey(hotkeyMemory, binding)), requested, restored);
        settingsChanges = settings.observe().to(value -> SwingUtilities.invokeLater(() -> {
            if (!closed) {
                applySettings();
                hotkey.bind(requestedHotkey());
            }
        }));
        locationChanges = settings.scanLocations.observe().to(value -> SwingUtilities.invokeLater(() -> {
            if (!closed) {
                rescan();
            }
        }));
        Theme.onChange(themeListener);
    }

    public void toggle() {
        if (closed) {
            return;
        }
        if (showing) {
            hideLauncher();
            return;
        }
        showing = true;
        input.setText("");
        status(effectiveHotkeyEnabled() && !hotkeyAvailable ? Translations.text("The launcher shortcut is unavailable.") : "");
        if (!isVisible()) {
            // The launcher always appears on the primary display, not the display under the pointer.
            GraphicsConfiguration display = GraphicsEnvironment.getLocalGraphicsEnvironment()
                    .getDefaultScreenDevice().getDefaultConfiguration();
            Rectangle bounds = display.getBounds();
            restingLocation = new Point(bounds.x + (bounds.width - getWidth()) / 2, bounds.y + bounds.height / 3);
            applyReveal(Animator.useAnimation() ? 0f : 1f);
        }
        focusedSinceShow = false;
        altSent = false;
        imeResetPending = true;
        activationDeadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(500);
        setFocusableWindowState(true);
        setVisible(true);
        toFront();
        activate();
        animateVisibility();
    }

    private void activate() {
        if (!showing || !isShowing()) {
            activationRetry.stop();
            return;
        }
        try {
            User32 windows = User32.INSTANCE;
            HWND launcher = new HWND(Native.getComponentPointer(this));
            if (!launcher.equals(windows.GetForegroundWindow()) && !windows.SetForegroundWindow(launcher)
                    && activationDeadline - System.nanoTime() > 0) {
                // An IME hotkey handled by the keyboard hook may leave foreground permission
                // with the previous app. Alt lets Windows accept a new foreground request.
                if (!altSent && modifiersReleased(windows)) {
                    altSent = true;
                    tapAlt(windows);
                }
                activationRetry.start();
                return;
            }
        } catch (RuntimeException | LinkageError e) {
            System.err.println("Launcher focus: " + e.getMessage());
        }
        activationRetry.stop();
        // A reopen during the exit animation can reuse focus without a new focus event.
        resetImeOnOpen();
        input.requestFocusInWindow();
    }

    private static boolean modifiersReleased(User32 windows) {
        return windows.GetAsyncKeyState(WinUser.VK_SHIFT) >= 0 && windows.GetAsyncKeyState(WinUser.VK_CONTROL) >= 0
                && windows.GetAsyncKeyState(WinUser.VK_MENU) >= 0
                && windows.GetAsyncKeyState(0x5B) >= 0 && windows.GetAsyncKeyState(0x5C) >= 0; // Left and right Windows keys.
    }

    private static void tapAlt(User32 windows) {
        INPUT[] events = (INPUT[]) new INPUT().toArray(2);
        for (int i = 0; i < events.length; i++) {
            INPUT event = events[i];
            event.type = new DWORD(INPUT.INPUT_KEYBOARD);
            event.input.setType(KEYBDINPUT.class);
            event.input.ki.wVk = new WORD(WinUser.VK_MENU);
            event.input.ki.dwFlags = new DWORD(i == 0 ? 0 : KEYBDINPUT.KEYEVENTF_KEYUP);
        }
        if (windows.SendInput(new DWORD(events.length), events, events[0].size()).intValue() == 1) {
            windows.SendInput(new DWORD(1), new INPUT[] {events[1]}, events[1].size());
        }
    }

    private void hideLauncher() {
        if (!showing) {
            return;
        }
        showing = false;
        activationRetry.stop();
        focusedSinceShow = false;
        presentation++;
        launching = false;
        setFocusableWindowState(false);
        animateVisibility();
    }

    private void animateVisibility() {
        cancelVisibilityAnimation();
        boolean opening = showing;
        float start = reveal;
        float target = opening ? 1f : 0f;
        Runnable settle = () -> {
            visibilityAnimation = null;
            if (!opening) {
                setVisible(false);
            }
            applyReveal(target);
        };
        if (!Animator.useAnimation() || start == target) {
            settle.run();
            return;
        }

        int duration = opening ? SHOW_DURATION : HIDE_DURATION;
        int remaining = Math.max(1, Math.round(duration * Math.abs(target - start)));
        visibilityAnimation = new Animator(remaining, fraction -> applyReveal(start + (target - start) * fraction), settle);
        visibilityAnimation.setInterpolator(opening ? CubicBezierEasing.EASE_OUT : CubicBezierEasing.EASE_IN);
        visibilityAnimation.start();
    }

    private void applyReveal(float amount) {
        reveal = amount;
        setLocation(restingLocation.x, restingLocation.y - Math.round(UIScale.scale(SLIDE_DISTANCE) * (1f - amount)));
        if (amount == 1f || getGraphicsConfiguration().getDevice().isWindowTranslucencySupported(WindowTranslucency.TRANSLUCENT)) {
            setOpacity(amount);
        }
    }

    private void cancelVisibilityAnimation() {
        if (visibilityAnimation != null) {
            visibilityAnimation.cancel();
            visibilityAnimation = null;
        }
    }

    private boolean effectiveHotkeyEnabled() {
        return settings.localHotkeyOverride.get() ? settings.localHotkeyEnabled.get() : settings.globalHotkey.get();
    }

    private GlobalHotkey.Binding requestedHotkey() {
        if (!effectiveHotkeyEnabled()) {
            return null;
        }
        if (settings.localHotkeyOverride.get()) {
            return new GlobalHotkey.Binding(settings.localHotkeyModifier.get().mask, settings.localVirtualKey());
        }
        return new GlobalHotkey.Binding(settings.modifier.get().mask, settings.virtualKey());
    }

    private static GlobalHotkey.Binding rememberedHotkey(Path file) {
        try {
            if (Files.isRegularFile(file)) {
                String[] fields = Files.readString(file, StandardCharsets.UTF_8).trim().split("\\s+");
                if (fields.length == 2) {
                    int modifiers = Integer.parseInt(fields[0]);
                    int key = Integer.parseInt(fields[1]);
                    int allowed = WinUser.MOD_ALT | WinUser.MOD_CONTROL | WinUser.MOD_SHIFT;
                    if ((modifiers & ~allowed) == 0 && key >= 1 && key <= 254) {
                        return new GlobalHotkey.Binding(modifiers, key);
                    }
                }
            }
        } catch (IOException | RuntimeException ignored) {
        }
        return null;
    }

    private static void rememberHotkey(Path file, GlobalHotkey.Binding binding) {
        try {
            if (binding == null) {
                Files.deleteIfExists(file);
            } else {
                Files.createDirectories(file.getParent());
                Files.writeString(file, binding.modifiers() + " " + binding.key(), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            System.err.println("Launcher shortcut memory: " + e.getMessage());
        }
    }

    private void applySettings() {
        Font font = Theme.font(Font.PLAIN, 13);
        input.setFont(font);
        results.setFont(font);
        results.setFixedCellHeight(Math.max(24, results.getFontMetrics(font).getHeight() + 6));
        status.setFont(font);
        results.repaint();
        resizeToContents();
    }

    private void bind(String key, Runnable action) {
        input.getInputMap().put(KeyStroke.getKeyStroke(key), key);
        input.getActionMap().put(key, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                action.run();
            }
        });
    }

    private void refresh(boolean keepSelection) {
        if (!showing) {
            return;
        }
        Object selected = keepSelection ? results.getSelectedValue() : null;
        String text = input.getText().strip();
        matches.clear();
        if (!text.isEmpty()) {
            Object command = commandWithArgument(text);
            if (command != null) {
                matches.addElement(command);
            } else if (text.startsWith("/")) {
                String prefix = text.toLowerCase(Locale.ROOT);
                for (Command candidate : Command.values()) {
                    if (candidate.slashForm().startsWith(prefix)) {
                        matches.addElement(candidate);
                    }
                }
                if (matches.isEmpty()) {
                    index.search(text, 30).forEach(matches::addElement);
                }
            } else {
                addBareMatches(text);
            }
        }
        if (!matches.isEmpty()) {
            int row = matches.indexOf(selected);
            Object first = matches.firstElement();
            // A path-only match must not take Enter away from a directly typed file or folder.
            if (row < 0 && (!(first instanceof Path path) || ApplicationIndex.matchesFileName(path, text))) {
                row = 0;
            }
            if (row >= 0) {
                results.setSelectedIndex(row);
                results.ensureIndexIsVisible(row);
            }
        }
        scroll.setVisible(!matches.isEmpty());
        resizeToContents();
    }

    private void addBareMatches(String text) {
        String query = text.toLowerCase(Locale.ROOT);
        for (Command command : Command.values()) {
            if (!command.url.isEmpty() || command.text.startsWith("/") || !command.text.contains(query)) {
                continue;
            }
            if (command.text.equals(query)) {
                matches.add(0, command);
            } else {
                matches.addElement(command);
            }
        }
        for (FavoriteFolders.Favorite favorite : FavoriteFolders.findByAlias(text)) {
            matches.addElement(new FavoriteResult(favorite.path(), favorite.alias()));
        }
        index.search(text, 30).forEach(matches::addElement);
    }

    private void moveSelection(int direction) {
        if (!matches.isEmpty()) {
            int row = Math.clamp(results.getSelectedIndex() + direction, 0, matches.size() - 1);
            results.setSelectedIndex(row);
            results.ensureIndexIsVisible(row);
        }
    }

    private static Object commandWithArgument(String text) {
        String commandText = text.startsWith("/") ? text.substring(1) : text;
        String[] parts = COMMAND_SEPARATOR.split(commandText, 2);
        if (parts.length != 2) {
            return null;
        }
        if (Command.CHANGE_DIRECTORY.text.equalsIgnoreCase(parts[0])) {
            int slot = parts[1].length() == 1 ? parts[1].charAt(0) - '0' : -1;
            return slot >= 0 && slot <= 9 ? new FavoriteJump(slot) : Command.CHANGE_DIRECTORY;
        }
        for (Command command : Command.values()) {
            if (!command.url.isEmpty() && command.text.equalsIgnoreCase(parts[0])) {
                return new WebSearch(command, parts[1]);
            }
        }
        return null;
    }

    private void execute() {
        if (!showing || launching) {
            return;
        }
        String text = input.getText().strip();
        Object selected = results.getSelectedValue();
        if (selected instanceof WebSearch web) {
            launch(web.url(), null);
        } else if (selected instanceof FavoriteJump favorite) {
            openFavorite(favorite.slot());
        } else if (selected instanceof FavoriteResult favorite) {
            openFavoritePath(favorite.path());
        } else if (selected instanceof Command command) {
            switch (command) {
                case CHANGE_DIRECTORY -> status(Translations.text("Enter a favorite number from 0 to 9, for example: cd 1."));
                case CONFIG -> showPane("settings");
                case CONSOLE -> showPane("console");
                case DISPLAY_TOGGLE -> launch(WindowsDisplayMode::toggle);
                case FILE -> showPane("files");
                case IMAGE -> showPane("image");
                case MEDIA -> showPane("viewer");
                case VIDEO -> showPane("video");
                case EXIT -> {
                    hideLauncher();
                    exit.run();
                }
                case RESTART -> {
                    hideLauncher();
                    Toybox.restart();
                }
                case SCAN -> {
                    input.setText("");
                    rescan();
                }
                case AMAZON, GOOGLE -> status(Translations.text("Enter a query after {0}.", command.text));
            }
        } else if (text.isEmpty()) {
            hideLauncher();
        } else {
            launch(text, selected instanceof Path path ? path : null);
        }
    }

    private void showPane(String pane) {
        hideLauncher();
        openPane.accept(pane);
    }

    private void openFavorite(int slot) {
        Path path = FavoriteFolders.folderForShortcut(slot);
        if (path == null) {
            status(Translations.text("No favorite is assigned to slot {0}.", slot));
            return;
        }
        openFavoritePath(path);
    }

    private void openFavoritePath(Path path) {
        hideLauncher();
        openFavorite.accept(path);
    }

    private void rescan() {
        int current = presentation;
        if (showing) {
            status(Translations.text("Scanning for applications…"));
        }
        index.rescan(() -> {
            refresh(true);
            if (showing && presentation == current) {
                status(Translations.text("Indexed {0} applications.", index.size()));
            }
        });
    }

    private void launch(String text, Path selected) {
        Path suggested = selected == null && !matches.isEmpty() && matches.firstElement() instanceof Path path ? path : null;
        launch(() -> {
            if (selected != null) {
                open(selected);
            } else if (text.regionMatches(true, 0, "https://", 0, 8) || text.regionMatches(true, 0, "http://", 0, 7)) {
                Desktop.getDesktop().browse(URI.create(text));
            } else {
                Path path = existingPath(text);
                if (path != null) {
                    open(path);
                } else if (suggested != null) {
                    open(suggested);
                } else {
                    new ProcessBuilder(text.split("\\s+")).start();
                }
            }
        });
    }

    private void launch(LaunchAction action) {
        int current = presentation;
        launching = true;
        launches.execute(() -> {
            String failure = null;
            try {
                action.run();
            } catch (Exception e) {
                failure = e.getMessage() == null ? e.toString() : e.getMessage();
            }
            String message = failure;
            SwingUtilities.invokeLater(() -> {
                if (showing && current == presentation) {
                    launching = false;
                    if (message == null) {
                        hideLauncher();
                    } else {
                        status(Translations.text("Could not launch: {0}", message));
                    }
                }
            });
        });
    }

    private void open(Path path) throws IOException {
        WindowsShellExecute.open(path);
        history.record(path);
    }

    private static Path existingPath(String text) {
        try {
            Path file = Path.of(text);
            return Files.exists(file) ? file : null;
        } catch (InvalidPathException ignored) {
            return null;
        }
    }

    private static Icon searchIcon() {
        Icon magnifier = Icons.search(18, Theme.MUTED);
        return new Icon() {
            @Override
            public void paintIcon(Component component, Graphics graphics, int x, int y) {
                magnifier.paintIcon(component, graphics, x + UIScale.scale(SEARCH_ICON_PADDING), y + 1);
            }

            @Override
            public int getIconWidth() {
                return magnifier.getIconWidth() + 2 * UIScale.scale(SEARCH_ICON_PADDING);
            }

            @Override
            public int getIconHeight() {
                return magnifier.getIconHeight();
            }
        };
    }

    private Icon icon(Path path) {
        return icons.computeIfAbsent(path, file -> {
            if (!closed) {
                iconLoader.execute(() -> {
                    try {
                        Icon icon = FileSystemView.getFileSystemView().getSystemIcon(file.toFile(), 16, 16);
                        if (icon != null) {
                            icons.put(path, icon);
                            SwingUtilities.invokeLater(results::repaint);
                        }
                    } catch (RuntimeException ignored) {
                        // The file or its shell extension may no longer be available.
                    }
                });
            }
            return EMPTY_ICON;
        });
    }

    private void status(String message) {
        status.setText(message);
        status.setToolTipText(message);
        status.setVisible(!message.isBlank());
        resizeToContents();
    }

    private void resizeToContents() {
        scroll.setPreferredSize(new Dimension(0, Math.min(6, matches.size()) * results.getFixedCellHeight() + 4));
        setSize(settings.width.get(), getContentPane().getPreferredSize().height);
        validate();
    }

    private final class ContentPanel extends JPanel {

        ContentPanel() {
            super(new BorderLayout(0, 6));
        }

        @Override
        protected boolean isPaintingOrigin() {
            return !LauncherWindow.this.isOpaque();
        }

        @Override
        protected void paintChildren(Graphics graphics) {
            super.paintChildren(graphics);
            if (!LauncherWindow.this.isOpaque()) {
                // Keep the rounded corners and gaps transparent; only back the text areas.
                paintInterior(graphics, input);
                paintInterior(graphics, scroll);
                paintInterior(graphics, status);
            }
        }

        private void paintInterior(Graphics graphics, JComponent child) {
            if (child.isVisible()) {
                Rectangle area = SwingUtilities.calculateInnerArea(child, null);
                area.translate(child.getX(), child.getY());
                OpaquePainting.paint(graphics, area, child.getBackground(), super::paintChildren);
            }
        }
    }

    /** Resets the focused field's IME once per opening, leaving IME keys available afterwards. */
    private void resetImeOnOpen() {
        if (!showing || !imeResetPending || !input.isFocusOwner()) {
            return;
        }
        imeResetPending = false;
        try {
            var context = input.getInputContext();
            Locale locale = context.getLocale();
            if (locale != null && Locale.JAPANESE.getLanguage().equals(locale.getLanguage()) && !context.isCompositionEnabled()) {
                // Windows can retain Japanese input from the previous field even when this
                // context reports OFF. Force an actual ON-to-OFF transition in that case.
                context.setCompositionEnabled(true);
            }
            context.setCompositionEnabled(false);
        } catch (UnsupportedOperationException ignored) {
            // The current input method does not expose a composition switch.
        }
    }

    private static ExecutorService worker(String name) {
        return Executors.newSingleThreadExecutor(runnable -> Thread.ofPlatform().daemon().name(name).unstarted(runnable));
    }

    @Override
    public void close() {
        closed = true;
        showing = false;
        cancelVisibilityAnimation();
        Theme.removeOnChange(themeListener);
        activationRetry.stop();
        settingsChanges.dispose();
        locationChanges.dispose();
        hotkey.close();
        index.close();
        launches.shutdown();
        iconLoader.shutdownNow();
        dispose();
    }
}
