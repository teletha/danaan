/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.setting.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;

import kiss.I;
import laevatain.ARXTextBinding;
import laevatain.action.ui.ShortcutPanel;
import laevatain.api.ComponentHelper;
import laevatain.component.ARXButton;
import laevatain.component.ARXComboBox;
import laevatain.component.ARXFileChooser;
import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXLabel;
import laevatain.component.ARXPanel;
import laevatain.component.ARXTextField;
import laevatain.component.ARXToast;
import laevatain.component.ARXToggle;
import laevatain.composite.ARXSettingsPane;
import laevatain.composite.PreferenceControls;
import laevatain.preference.GcSettings;
import laevatain.preference.Icons;
import laevatain.preference.Preferences.Preference;
import laevatain.preference.Theme;
import laevatain.preference.ThemeSettings;
import laevatain.util.InspectorSupport;
import laevatain.util.Language;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.AppIcon;
import tuatha.de.danaan.action.ActionId;
import tuatha.de.danaan.action.DanaanActions;
import tuatha.de.danaan.launcher.LauncherWindow;
import tuatha.de.danaan.opencode.OpenCodeSettings;
import tuatha.de.danaan.setting.AiEditSettings;
import tuatha.de.danaan.setting.AppIconSettings;
import tuatha.de.danaan.setting.ConsoleSettings;
import tuatha.de.danaan.setting.DanbooruSettings;
import tuatha.de.danaan.setting.FileListSettings;
import tuatha.de.danaan.setting.FileSettings;
import tuatha.de.danaan.setting.GitSyncSettings;
import tuatha.de.danaan.setting.LauncherSettings;
import tuatha.de.danaan.setting.LibrarySettings;
import tuatha.de.danaan.setting.NotificationSettings;
import tuatha.de.danaan.setting.NushellSettings;
import tuatha.de.danaan.setting.SettingsBackup;
import tuatha.de.danaan.setting.WindowSettings;
import tuatha.de.danaan.sync.GitSyncService;
import tuatha.de.danaan.terminal.ui.ConsoleBackgrounds;
import tuatha.de.danaan.terminal.ui.TerminalFonts;
import tuatha.de.danaan.util.ArchiveSettings;
import tuatha.de.danaan.util.VideoThumbnailSettings;
import tuatha.de.danaan.util.Translations;

/**
 * ToyBox's settings page: the reusable {@link ARXSettingsPane} scaffold - searchable rail, anchored
 * sections, glide scrolling and cards - filled with the application's appearance, font, language
 * and system settings. Captions are written in English and translated by
 * {@link I#translate(String, Object...)},
 * so both the page and its search follow the language picked on the language section.
 */
public final class SettingsPanel extends JPanel implements ComponentHelper<SettingsPanel> {
    /** Notifications sent back to the owner after a setting changed. */
    public interface Listener {
        void onFontChanged(float ratio);

        /** Called when the file manager's list font size changes on its own. */
        default void onFileListFontChanged() {
        }

        /** Called when the file manager's row height changes on its own. */
        default void onFileListRowHeightChanged() {
        }

        void onThemeChanged();

        default void onAppIconChanged() {
        }

        void onManageFolders();

        /** Called when the user asks to inspect the Git synchronization history. */
        default void onGitManagement() {
        }

        /** Called when the development UI inspectors are switched on or off. */
        default void onUiInspectorChanged(boolean enabled) {
        }

        /** Called when the file manager's hidden-file filter changes. */
        default void onHiddenFilesChanged() {
        }

        /** Called when the file size unit step changes. */
        default void onSizeUnitsChanged() {
        }
    }

    private static final String APPEARANCE = "appearance";

    private static final String NUSHELL = "nushell";

    private static final String FILES = "files";

    private static final String SHORTCUTS = "shortcuts";

    private static final String LAUNCHER = "launcher";

    private static final String FONTS = "fonts";

    private static final String LIBRARY = "library";

    private static final String AI_EDIT = "aiEdit";

    private static final String OPENCODE = "opencode";

    private static final String GIT_MANAGEMENT = "gitManagement";

    private static final String SYSTEM = "system";

    private static final String NOTIFICATIONS = "notifications";

    private static final String SETTINGS_SYNC = "settings-sync";

    /** The number of theme tiles across the appearance picker. */
    private static final int THEME_COLUMNS = 4;

    /**
     * The themes shown before the list is opened up: a spread of well known light and dark
     * palettes, chosen so the twelve tiles already cover most tastes.
     */
    private static final Set<String> RECOMMENDED = Set
            .of("Arc", "GitHub (Material)", "Solarized Light", "Light Owl (Material)", "Gray", "Dracula", "Nord", "Monokai Pro", "One Dark", "Cobalt 2");

    /** The scope of the tile grid: the picks, or everything. */
    private static final String[] THEMES = {"All themes", "Light themes", "Dark themes"};

    private final Listener listener;

    private final GoogleSettingsControls settingsSync;

    private final ARXSettingsPane pane = new ARXSettingsPane(I.translate("Settings"));

    private final ShortcutPanel<ActionId> shortcuts = new ShortcutPanel<>(DanaanActions.SHORTCUTS, DanaanActions.SHORTCUT_AREAS, DanaanActions::shortcutArea);

    /** The preview tiles by theme id, so choosing a theme can refresh every badge. */
    private final Map<String, ThemeTile> themeTiles = new LinkedHashMap<>();

    private JPanel themeGrid;

    /** Current number of tile rows, used to pin the grid's height against stale parent sizes. */
    private int themeRows = 1;

    private ARXButton moreButton;

    private JLabel themeCount;

    private ARXComboBox<String> themeScope;

    private boolean expanded;

    private JLabel preview;

    public SettingsPanel(Listener listener) {
        this.listener = listener;
        settingsSync = new GoogleSettingsControls(this, () -> {
            refreshTheme();
            listener.onThemeChanged();
        });
        layout(new MigLayout("insets 0, hideMode 3")).opaque(true).background(Theme.BACKGROUND);
        add(pane, "grow, push");
        // The search box narrows the page to the rows which answer to it, in any language.
        pane.search(ARXSettingsPane.Text.of("Search settings"), ARXSettingsPane.Text.of("No settings match your search"));
        backupActions();
        appearanceSection();
        fontSection();
        filesSection();
        nushellSection();
        shortcutsSection();
        if (LauncherWindow.supported()) {
            launcherSection();
        }
        librarySection();
        aiEditSection();
        openCodeSection();
        gitManagementSection();
        notificationSection();
        settingsSyncSection();
        systemSection();
        pane.show(APPEARANCE);
        InspectorSupport.register(this);
    }

    /** Two compact buttons beside the search field: write the whole profile out, or restore one. */
    private void backupActions() {
        JPanel actions = new ARXFlexPanel().gap(4).spacer();
        actions.add(iconButton(Icons.exportSettings(), "Export settings", this::exportSettings));
        actions.add(iconButton(Icons.importSettings(), "Import settings", this::importSettings));
        pane.searchAccessory(actions);
    }

    private ARXButton iconButton(Icon icon, String sentence, Runnable action) {
        // Translations arrive asynchronously (and may change with the language), so the factory binds
        // the live variable instead of freezing the English text with a single get().
        return ARXButton.icon(icon, I.translate(sentence), action);
    }

    /** Saves every application preference to a file chosen by the user. */
    private void exportSettings() {
        JFileChooser chooser = new JFileChooser(ARXFileChooser.ChooserLocations.getOrNull("settingsBackup"));
        chooser.setDialogTitle(Translations.text("Export settings"));
        chooser.setSelectedFile(new File("danaan-settings.zip"));
        chooser.setFileFilter(new FileNameExtensionFilter(Translations.text("Settings backup"), "zip"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File chosen = chooser.getSelectedFile();
        ARXFileChooser.ChooserLocations.remember("settingsBackup", chosen.getParentFile());
        Path file = chosen.toPath();
        if (!file.toString().toLowerCase(java.util.Locale.ROOT).endsWith(".zip")) {
            file = Path.of(file + ".zip");
        }
        try {
            SettingsBackup.exportTo(file);
            JOptionPane.showMessageDialog(this, Translations.text("Settings exported to %1$s", file), Translations.text("Export settings"), JOptionPane.INFORMATION_MESSAGE);
        } catch (IOException e) {
            I.error("danaan", e);
            JOptionPane.showMessageDialog(this, Translations.text("Could not export the settings."), Translations.text("Export settings"), JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Replaces the current preferences with a previously exported file. */
    private void importSettings() {
        JFileChooser chooser = new JFileChooser(ARXFileChooser.ChooserLocations.getOrNull("settingsBackup"));
        chooser.setDialogTitle(Translations.text("Import settings"));
        chooser.setFileFilter(new FileNameExtensionFilter(Translations.text("Settings backup"), "zip"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File chosen = chooser.getSelectedFile();
        ARXFileChooser.ChooserLocations.remember("settingsBackup", chosen.getParentFile());
        int confirm = JOptionPane.showConfirmDialog(this, Translations.text("Replace all current settings with this backup?"), Translations.text("Import settings"), JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }
        try {
            SettingsBackup.importFrom(chosen.toPath());
            // Theme and language are read from Preferences here, so they change immediately; the
            // window layout is read at startup and needs the restart offered below.
            Theme.install();
            Language.install();
            refreshTheme();
            listener.onThemeChanged();
            int restart = JOptionPane.showConfirmDialog(this, Translations.text("Settings imported. Restart ToyBox to apply every setting?"), Translations.text("Import settings"), JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (restart == JOptionPane.YES_OPTION) {
                tuatha.de.danaan.Toybox.restart();
            }
        } catch (IOException e) {
            I.error("danaan", e);
            JOptionPane.showMessageDialog(this, Translations.text("Could not import the settings."), Translations.text("Import settings"), JOptionPane.ERROR_MESSAGE);
        }
    }

    /**
     * Builds a row with a preview, its opacity, fitting and cover anchor for one console background
     * setting.
     */
    private ARXSettingsPane.Row consoleBackgroundRow(String caption, String description, String theme, Preference<String> image, Preference<Integer> opacity, Preference<ConsoleSettings.Fit> fit, Preference<ConsoleSettings.Position> position) {
        JPanel controls = new JPanel(new BorderLayout(10, 0));
        controls.setOpaque(false);
        controls.add(backgroundPreview(image, position), BorderLayout.WEST);

        JPanel settings = new JPanel(new MigLayout("insets 0, gap 6 10, wrap 2, aligny center", "[]8[]"));
        settings.setOpaque(false);
        JComponent opacityInput = PreferenceControls.input(opacity);
        opacityInput.setPreferredSize(new Dimension(100, 30));
        opacityInput.setMinimumSize(new Dimension(100, 30));
        JComponent fitInput = PreferenceControls.input(fit);
        fitInput.setPreferredSize(new Dimension(100, 30));
        fitInput.setMinimumSize(new Dimension(100, 30));
        JComponent positionInput = PreferenceControls.input(position);
        positionInput.setPreferredSize(new Dimension(100, 30));
        positionInput.setMinimumSize(new Dimension(100, 30));
        positionInput.setToolTipText(Translations.text("Only applies when the picture is covered."));
        // The anchor only has meaning while the picture covers the canvas.
        positionInput.setEnabled(fit.get() == ConsoleSettings.Fit.COVER);
        ARXTextBinding.onChange(fit, value -> positionInput.setEnabled(value == ConsoleSettings.Fit.COVER));
        settings.add(fieldLabel("Opacity"));
        settings.add(opacityInput, "w 100!, h 30!");
        settings.add(fieldLabel("Fit"));
        settings.add(fitInput, "w 100!, h 30!");
        settings.add(fieldLabel("Position"));
        settings.add(positionInput, "w 100!, h 30!");
        controls.add(settings, BorderLayout.CENTER);

        return ARXSettingsPane.row(ARXSettingsPane.Text.of(caption), ARXSettingsPane.Text.of(description), controls)
                .keywords("console", "terminal", "background", "image", "wallpaper", "picture", theme, "opacity", "transparency", "fit", "cover", "contain", "position", "anchor", "top", "bottom", "left", "right", "center");
    }

    /** A small label for the compact controls beside the preview. */
    private static ARXLabel fieldLabel(String source) {
        ARXLabel label = new ARXLabel(I.translate(source));
        label.setFont(Theme.font(Font.PLAIN, 12));
        label.setForeground(Theme.MUTED);
        return label;
    }

    /**
     * Shows the picture currently set for a console background. The picture itself is the chooser;
     * a small close button in its corner clears it without taking a row of its own.
     */
    private JComponent backgroundPreview(Preference<String> image, Preference<ConsoleSettings.Position> position) {
        return new BackgroundPreviewTile(image, position);
    }

    /** One clickable preview which re-crops itself when the cover anchor changes. */
    private final class BackgroundPreviewTile extends JLayeredPane {
        private static final int WIDTH = 160;

        private static final int HEIGHT = 90;

        private final Preference<String> image;

        private final Preference<ConsoleSettings.Position> position;

        private final JLabel picture = new JLabel();

        private final JButton clear;

        /** The reduced source, kept so an anchor change does not decode it again. */
        private BufferedImage decoded;

        private String decodedSource;

        BackgroundPreviewTile(Preference<String> image, Preference<ConsoleSettings.Position> position) {
            this.image = image;
            this.position = position;
            setOpaque(false);
            setPreferredSize(new Dimension(WIDTH, HEIGHT));
            setMinimumSize(new Dimension(WIDTH, HEIGHT));

            picture.setHorizontalAlignment(SwingConstants.CENTER);
            picture.setVerticalAlignment(SwingConstants.CENTER);
            picture.setOpaque(true);
            picture.setBackground(Theme.SURFACE);
            picture.setForeground(Theme.MUTED);
            picture.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
            picture.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            picture.setBounds(0, 0, WIDTH, HEIGHT);
            picture.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    if (event.getButton() == MouseEvent.BUTTON1) {
                        chooseConsoleBackground(image);
                    }
                }
            });

            clear = new PreviewCloseButton(() -> image.set(""));
            clear.setBounds(WIDTH - 24, 2, 20, 20);
            add(picture, JLayeredPane.DEFAULT_LAYER);
            add(clear, JLayeredPane.PALETTE_LAYER);

            ARXTextBinding.onChange(image, this::show);
            ARXTextBinding.onChange(position, ignored -> render());
        }

        /** Loads a new source, or shows the placeholder when it is empty. */
        private void show(String source) {
            clear.setVisible(source != null && !source.isBlank());
            decoded = null;
            decodedSource = source;
            if (source == null || source.isBlank()) {
                showNo(source);
                return;
            }
            // Decoding a camera image takes long enough to freeze the page, so it happens
            // elsewhere.
            ConsoleBackgrounds.loadAsync(source, 320, loaded -> {
                // A slower decode must not overwrite the preview of a newer choice.
                if (!source.equals(decodedSource) || !source.equals(this.image.get())) {
                    return;
                }
                decoded = loaded;
                if (loaded == null) {
                    showNo(source);
                } else {
                    render();
                }
            });
        }

        /** Re-crops the already decoded picture for the current cover anchor. */
        private void render() {
            if (decoded == null) {
                return;
            }
            ConsoleSettings.Position anchor = position.get();
            picture.setText(null);
            picture.setIcon(new ImageIcon(ConsoleBackgrounds.cover(decoded, WIDTH, HEIGHT, anchor.x(), anchor.y())));
            picture.setToolTipText(decodedSource);
        }

        private void showNo(String source) {
            picture.setIcon(null);
            picture.setText(Translations.text("No image"));
            picture.setToolTipText(source == null || source.isBlank() ? Translations.text("Click to choose an image") : source);
        }
    }

    /** Lets the user pick a picture for the given console background setting. */
    private void chooseConsoleBackground(Preference<String> preference) {
        JFileChooser chooser = new JFileChooser(ARXFileChooser.ChooserLocations.getOrNull("consoleBackground"));
        chooser.setFileFilter(new FileNameExtensionFilter("Images", "png", "jpg", "jpeg", "gif", "webp", "bmp"));
        String current = preference.get();
        if (current != null && !current.isBlank()) {
            File file = new File(current);
            if (file.exists()) {
                chooser.setSelectedFile(file);
            }
        }
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File chosen = chooser.getSelectedFile();
            if (chosen != null) {
                ARXFileChooser.ChooserLocations.remember("consoleBackground", chosen.getParentFile());
                preference.set(chosen.getAbsolutePath());
            }
        }
    }

    /** The appearance section: a dozen preview tiles, opening up to every theme on request. */
    private void appearanceSection() {
        for (Theme.ThemeInfo theme : Theme.availableThemes()) {
            ThemeTile tile = new ThemeTile(theme);
            tile.addActionListener(event -> selectTheme(theme));
            themeTiles.put(theme.id(), tile);
        }
        ARXSettingsPane.Section section = pane.addSection(APPEARANCE, ARXSettingsPane.Text.of("Appearance"), ARXSettingsPane.Text
                .of("Choose how the application is coloured."), Icons.of("bxs:color"));
        // The brightness filter sits above the tiles; the expand/collapse control lives in the
        // grid's own header, at the top right of the cards it controls.
        themeScope = new ARXComboBox<>();
        themeScope.setSources(THEMES);
        themeScope.setFont(Theme.font(Font.PLAIN, 13));
        themeScope.setPreferredSize(new Dimension(160, 30));
        themeScope.addActionListener(event -> showThemes());
        ARXSettingsPane.Row filterRow = ARXSettingsPane
                .row(ARXSettingsPane.Text.of("Theme selection"), ARXSettingsPane.Text.of("Narrow the candidates by brightness"), themeScope)
                .keywords("theme", "selection", "filter", "brightness", "light", "dark");
        ConsoleSettings console = ConsoleSettings.get();
        List<ARXSettingsPane.Row> controls = new ArrayList<>(PreferenceControls.rows(Language.get()));
        controls.add(appIconRow());
        controls.add(filterRow);
        controls.add(consoleBackgroundRow("Console background (light)", "Picture behind the terminal text in light themes.", "light", console.backgroundImageLight, console.backgroundOpacityLight, console.backgroundFitLight, console.backgroundPositionLight));
        controls.add(consoleBackgroundRow("Console background (dark)", "Picture behind the terminal text in dark themes.", "dark", console.backgroundImageDark, console.backgroundOpacityDark, console.backgroundFitDark, console.backgroundPositionDark));
        section.addCard(controls);
        themeGrid = new ARXPanel(themeGridLayout()) {
            @Override
            public Dimension getPreferredSize() {
                Dimension size = super.getPreferredSize();
                size.height = gridHeight();
                return size;
            }

            @Override
            public Dimension getMinimumSize() {
                return new Dimension(0, gridHeight());
            }

            @Override
            public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, gridHeight());
            }
        };
        themeGrid.setOpaque(false);
        JPanel gridPanel = new ARXFlexPanel().vertical().gap(8);
        gridPanel.setOpaque(false);
        moreButton = new ARXButton("Show all themes", Icons.chevron(), ARXButton.Variant.SECONDARY, () -> {
            expanded = !expanded;
            showThemes();
        });
        moreButton.setFont(Theme.font(Font.PLAIN, 12));
        themeCount = ARXSettingsPane.value("");
        JPanel gridHeader = new ARXFlexPanel().gap(8).spacer();
        gridHeader.setOpaque(false);
        gridHeader.add(themeCount);
        gridHeader.add(moreButton);
        gridPanel.add(gridHeader, "growx");
        gridPanel.add(themeGrid, "growx, pushx");
        section.addContent(gridPanel, "theme", "themes", "colour", "color", "palette");
        showThemes();
    }

    private ARXSettingsPane.Row appIconRow() {
        var preference = AppIconSettings.get().icon;
        ARXComboBox<AppIcon> designs = new ARXComboBox<>(AppIcon.values());
        designs.setFont(Theme.font(Font.PLAIN, 13));
        designs.setPreferredSize(new Dimension(160, 30));
        designs.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focused) {
                super.getListCellRendererComponent(list, value, index, selected, focused);
                if (value instanceof AppIcon design) {
                    setText(Translations.text(design.label()));
                    setIcon(design.thumbnail(20));
                }
                return this;
            }
        });
        ARXTextBinding.onChange(preference, ignored -> {
            designs.setSelectedItem(AppIcon.current());
            listener.onAppIconChanged();
        });
        designs.addActionListener(event -> {
            if (designs.getSelectedItem() instanceof AppIcon chosen && chosen != AppIcon.current()) {
                preference.set(chosen.id());
            }
        });
        return ARXSettingsPane.row(ARXSettingsPane.Text.of("App icon"),
                ARXSettingsPane.Text.of("Choose the icon shown in the window and taskbar."), designs)
                .keywords("app", "icon", "logo", "taskbar", "window");
    }

    private void nushellSection() {
        NushellSettings settings = NushellSettings.get();
        List<ARXSettingsPane.Row> rows = new ArrayList<>(PreferenceControls.rows(settings, Set.of("customize")));
        rows.add(NushellColorPicker.row(settings.promptColor));
        rows.add(NushellColorPicker.row(settings.inputColor));
        rows.add(NushellColorPicker.row(settings.tableHeaderColor));
        pane.addSection(NUSHELL, ARXSettingsPane.Text.of("Console"), ARXSettingsPane.Text
                .of("Choose theme colors or custom colors for the prompt, input and table headings."), Icons.of("mdi:console"))
                .addCard(rows);
    }

    /** Rebuilds the tile grid from the current scope (picks or all) and the brightness filter. */
    private void showThemes() {
        String active = Theme.themeId();
        // The scope labels are translated, so the choice is read by index, not by text.
        int scope = themeScope == null ? 0 : Math.max(0, themeScope.getSelectedIndex());
        List<ThemeTile> visible = new java.util.ArrayList<>();
        for (ThemeTile tile : themeTiles.values()) {
            Theme.ThemeInfo theme = tile.theme();
            // The two hand tuned palettes are always in reach, as is the live theme even when it is
            // not one of the picks.
            boolean inScope = expanded || theme.builtin() || theme.id().equals(active) || RECOMMENDED.contains(theme.name());
            boolean matches = scope == 0 || theme.dark() == (scope == 2);
            if (inScope && matches) {
                visible.add(tile);
            }
        }
        int rows = Math.max(1, (visible.size() + THEME_COLUMNS - 1) / THEME_COLUMNS);
        themeRows = rows;
        themeGrid.setLayout(themeGridLayout());
        themeGrid.removeAll();
        for (ThemeTile tile : visible) {
            themeGrid.add(tile);
        }
        moreButton.setText(I.translate(expanded ? "Show suggested themes" : "Show all themes"));
        moreButton.setIcon(Icons.chevron(expanded));
        themeCount.setText(String.format(Language.locale(), "%1$d / %2$d", visible.size(), themeTiles.size()));
        themeGrid.revalidate();
        themeGrid.repaint();
        // The grid's height changed, so every ancestor's preferred size changed with it.
        for (java.awt.Component parent = themeGrid.getParent(); parent != null; parent = parent.getParent()) {
            if (parent instanceof javax.swing.JComponent component) {
                component.revalidate();
                component.repaint();
            }
        }
    }

    /** Height the tile grid insists on, independent of whatever size the parent hands it. */
    private int gridHeight() {
        return themeRows * 112 + Math.max(0, themeRows - 1) * 12;
    }

    /**
     * The layout of the tile grid: four columns of exactly equal width, twelve pixels apart in both
     * directions. A plain GridLayout is used because MigLayout sizes each grow column from the
     * widest tile in it, which makes the columns uneven when the full theme list is shown.
     */
    private static java.awt.GridLayout themeGridLayout() {
        return new java.awt.GridLayout(0, THEME_COLUMNS, 12, 12);
    }

    private void selectTheme(Theme.ThemeInfo theme) {
        if (theme.id().equals(Theme.themeId())) {
            return;
        }
        Theme.setTheme(theme.id());
        refreshTheme();
        listener.onThemeChanged();
    }

    /**
     * Re-reads the active theme after it changed elsewhere - the toolbar's dark mode button or the
     * menu - so the badges, the visible picks and the system page all agree again.
     */
    public void refreshTheme() {
        syncThemeTiles();
        showThemes();
    }

    /** Repaints the tiles so the badge follows the now active theme. */
    private void syncThemeTiles() {
        for (ThemeTile tile : themeTiles.values()) {
            tile.repaint();
        }
    }

    /** The library section: how it finds, indexes and deletes images. */
    private void librarySection() {
        // The archive choice and thumbnail position are generated from their Preferences fields;
        // a newly registered archive is indexed on the next scan without a restart.
        ARXButton manage = new ARXButton(I.translate("Manage watched folders"), Icons
                .folder(15, Theme.MUTED), ARXButton.Variant.SECONDARY, listener::onManageFolders);
        manage.setFont(Theme.font(Font.PLAIN, 12));
        ARXSettingsPane.Section section = pane.addSection(LIBRARY, ARXSettingsPane.Text.of("Library"), ARXSettingsPane.Text
                .of("Choose how the library scans, indexes and deletes images."), Icons.image());
        List<ARXSettingsPane.Row> rows = new ArrayList<>();
        rows.addAll(PreferenceControls.rows(ArchiveSettings.get()));
        rows.addAll(PreferenceControls.rows(VideoThumbnailSettings.get()));
        rows.add(ARXSettingsPane
                .row(ARXSettingsPane.Text.of("Watched folders"), ARXSettingsPane.Text.of("Add or remove folders and rescan them."), manage)
                .keywords("folder", "folders", "watch", "watched", "manage", "rescan"));
        rows.add(danbooruFolderRow(DanbooruSettings.get()));
        rows.addAll(PreferenceControls.rows(LibrarySettings.get()));
        section.addCard(rows);
    }

    /** The AI edit section: the OpenCode command behind text-driven photo edits. */
    private void aiEditSection() {
        ARXSettingsPane.Section section = pane.addSection(AI_EDIT, ARXSettingsPane.Text.of("AI edit"), ARXSettingsPane.Text
                .of("Edit photos with text instructions through OpenCode. The original is never modified."),
                Icons.pencil(16, Theme.MUTED));
        List<ARXSettingsPane.Row> rows = new ArrayList<>();
        rows.add(ARXSettingsPane.row(ARXSettingsPane.Text.of("API key"), ARXSettingsPane.Text
                .of("Stored by OpenCode itself. Run opencode auth login in a terminal to set it."),
                ARXSettingsPane.value("opencode auth login")));
        rows.addAll(PreferenceControls.rows(AiEditSettings.get()));
        section.addCard(rows);
    }

    /** The OpenCode section: how long conversations shared with the TUI are kept. */
    private void openCodeSection() {
        ARXSettingsPane.Section section = pane.addSection(OPENCODE, ARXSettingsPane.Text.of("OpenCode"), ARXSettingsPane.Text
                .of("Keep OpenCode sessions for a set number of days and remove older ones automatically."),
                Icons.of("mdi:code-tags", 16, Theme.MUTED));
        section.addCard(PreferenceControls.rows(OpenCodeSettings.get(), Set.of("sessionRetentionDays")));
    }

    /** Lets the user choose the root folder that receives Danbooru downloads. */
    private ARXSettingsPane.Row danbooruFolderRow(DanbooruSettings settings) {
        JPanel control = new JPanel(new java.awt.BorderLayout(6, 0));
        control.setOpaque(false);
        control.add(PreferenceControls.input(settings.libraryFolder), java.awt.BorderLayout.CENTER);
        ARXButton browse = new ARXButton("参照", Icons
                .folder(14, Theme.MUTED), ARXButton.Variant.SECONDARY, () -> chooseDanbooruFolder(settings));
        JPanel actions = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 6, 0));
        actions.setOpaque(false);
        actions.add(browse);
        control.add(actions, java.awt.BorderLayout.EAST);
        return ARXSettingsPane
                .row(ARXSettingsPane.Text.of("Danbooru library folder"), ARXSettingsPane.Text
                        .of("Root folder for pictures collected from Danbooru."), control)
                .keywords("danbooru", "library", "folder", "download", "image");
    }

    private void chooseDanbooruFolder(DanbooruSettings settings) {
        JFileChooser chooser = new JFileChooser(ARXFileChooser.ChooserLocations.getOrNull("danbooruLibrary"));
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        String current = settings.libraryFolder.get();
        if (current != null && !current.isBlank()) {
            File folder = new File(current);
            if (folder.isDirectory()) {
                chooser.setCurrentDirectory(folder);
            }
        }
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File chosen = chooser.getSelectedFile();
            if (chosen != null) {
                ARXFileChooser.ChooserLocations.remember("danbooruLibrary", chosen);
                settings.libraryFolder.set(chosen.getAbsolutePath());
            }
        }
    }

    /** The Git management section: manual repository actions and hourly synchronization. */
    private void gitManagementSection() {
        GitSyncSettings settings = GitSyncSettings.get();
        ARXSettingsPane.Section section = pane.addSection(GIT_MANAGEMENT, ARXSettingsPane.Text.of("Git management"), ARXSettingsPane.Text
                .of("Manage local repositories and keep them in sync with their remotes."), Icons.of("mdi:source-branch", 16, Theme.MUTED));
        List<ARXSettingsPane.Row> rows = new ArrayList<>();
        rows.add(ARXSettingsPane.row(ARXSettingsPane.Text.of("Automatic sync"), ARXSettingsPane.Text
                .of("Pull remote changes automatically. Local changes are not committed or pushed."), PreferenceControls
                        .input(settings.enabled))
                .keywords("git", "sync", "pull", "fetch", "schedule", "automatic"));
        rows.add(ARXSettingsPane
                .row(ARXSettingsPane.Text.of("Sync interval (hours)"), ARXSettingsPane.Text
                        .of("How often the automatic synchronization runs."), PreferenceControls.input(settings.intervalHours))
                .keywords("git", "sync", "interval", "hours", "schedule"));
        rows.add(gitManagementRootRow(settings));
        rows.add(gitManagementManualRow());
        rows.add(gitManagementHistoryRow());
        section.addCard(rows);
    }

    private ARXSettingsPane.Row gitManagementRootRow(GitSyncSettings settings) {
        ARXTextField root = new ARXTextField(settings.root.get());
        root.setFont(Theme.font(Font.PLAIN, 13));
        root.setPreferredSize(new Dimension(320, 30));
        Runnable save = () -> settings.root.set(root.getText().trim());
        root.addActionListener(event -> save.run());
        root.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent event) {
                save.run();
            }
        });
        root.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                save.run();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                save.run();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                save.run();
            }
        });
        ARXButton choose = new ARXButton(I.translate("Choose folder"), Icons.folder(15, Theme.MUTED), ARXButton.Variant.SECONDARY, () -> {
            JFileChooser chooser = new JFileChooser(ARXFileChooser.ChooserLocations.getOrNull("gitSyncRoot"));
            chooser.setDialogTitle(Translations.text("Choose repository folder"));
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                File selected = chooser.getSelectedFile();
                if (selected != null) {
                    ARXFileChooser.ChooserLocations.remember("gitSyncRoot", selected);
                    root.setText(selected.getAbsolutePath());
                    save.run();
                }
            }
        });
        JPanel editor = new JPanel(new BorderLayout(8, 0));
        editor.setOpaque(false);
        editor.add(root, BorderLayout.CENTER);
        editor.add(choose, BorderLayout.EAST);
        return ARXSettingsPane
                .row(ARXSettingsPane.Text.of("Repository folder"), ARXSettingsPane.Text
                        .of("Folder whose direct subfolders are Git repositories."), editor)
                .keywords("git", "repository", "folder", "root", "development");
    }

    private ARXSettingsPane.Row gitManagementManualRow() {
        ARXLabel status = new ARXLabel(I.translate("Not run yet"));
        status.setFont(Theme.font(Font.PLAIN, 12));
        status.setForeground(Theme.MUTED);
        GitSyncService.addListener(new GitSyncService.Listener() {
            @Override
            public void syncStarted() {
                status.setText(Translations.text("Syncing…"));
            }

            @Override
            public void syncFinished(GitSyncService.Report report) {
                status.setText(gitManagementSummary(report));
            }
        });
        GitSyncService.Report last = GitSyncService.lastReport();
        if (GitSyncService.isRunning()) {
            status.setText(Translations.text("Syncing…"));
        } else if (last != null) {
            status.setText(gitManagementSummary(last));
        }
        ARXButton sync = new ARXButton(I.translate("Sync now"), Icons
                .refresh(14, Theme.ACCENT_DARK), ARXButton.Variant.SECONDARY, GitSyncService::syncNow);
        sync.setFont(Theme.font(Font.PLAIN, 12));
        JPanel controls = new ARXFlexPanel().gap(8).spacer();
        controls.setOpaque(false);
        controls.add(status);
        controls.add(sync);
        return ARXSettingsPane
                .row(ARXSettingsPane.Text.of("Sync now"), ARXSettingsPane.Text.of("Run a synchronization immediately."), controls)
                .keywords("git", "sync", "now", "manual", "fetch", "pull");
    }

    private ARXSettingsPane.Row gitManagementHistoryRow() {
        ARXButton open = new ARXButton(I.translate("View history"), Icons
                .of("mdi:source-branch", 14, Theme.MUTED), ARXButton.Variant.SECONDARY, listener::onGitManagement);
        open.setFont(Theme.font(Font.PLAIN, 12));
        return ARXSettingsPane
                .row(ARXSettingsPane.Text.of("Sync history"), ARXSettingsPane.Text
                        .of("Inspect recent synchronization results in the Git management activity."), open)
                .keywords("git", "sync", "log", "history", "results");
    }

    private static String gitManagementSummary(GitSyncService.Report report) {
        return Translations.text("{0} synced, {1} up to date, {2} need decision, {3} failed", report.synced(), report.upToDate(), report
                .conflicts(), report.failed());
    }

    /** Toast defaults: the section and its rows are generated from the preferences object. */
    private void notificationSection() {
        ARXButton test = new ARXButton(I.translate("Send test notification"), Icons
                .of("mdi:bell", 14, Theme.MUTED), ARXButton.Variant.SECONDARY, this::showTestNotification);
        PreferenceControls
                .addTo(pane, NOTIFICATIONS, Icons.of("mdi:bell"), NotificationSettings.get(), ARXSettingsPane
                        .row(ARXSettingsPane.Text.of("Test notification"), ARXSettingsPane.Text
                                .of("Show a notice with the current settings."), test)
                        .keywords("test", "notice", "notification", "preview"));
    }

    /** Publishes a notice using the settings currently shown on this page. */
    private void showTestNotification() {
        new ARXToast(this).show(ARXToast.Severity.INFO, Translations.text("This is a test notification."));
    }

    /** The font section: family and size controls plus a live preview card. */
    private void fontSection() {
        ThemeSettings settings = ThemeSettings.get();
        FileListSettings fileList = FileListSettings.get();
        ARXComboBox<String> family = new ARXComboBox<>(Theme.availableFontFamilies()).searchable("Search fonts");
        family.setSelectedItem(Theme.fontFamily());
        family.setFont(Theme.font(Font.PLAIN, 13));
        family.setMinimumSize(new Dimension(240, 30));
        family.setPreferredSize(new Dimension(240, 30));
        family.addActionListener(event -> {
            if (family.getSelectedItem() instanceof String chosen) {
                Theme.setFont(chosen, Theme.fontSize());
                refreshPreview();
                listener.onFontChanged(1f);
            }
        });

        // The generated size rows write straight into ThemeSettings; Theme applies the new values
        // through its own observer. These listeners keep the explicit component fonts and the
        // preview in step, using the previous base size for the scaling ratio.
        int[] previousSize = {settings.fontSize.get()};
        settings.fontSize.observe().to(value -> {
            listener.onFontChanged((float) value / previousSize[0]);
            previousSize[0] = value;
            refreshPreview();
        });
        fileList.fileListFontSize.observe().to(value -> listener.onFileListFontChanged());
        fileList.fileListRowHeight.observe().to(value -> listener.onFileListRowHeightChanged());

        preview = new ARXLabel("Aa Bb あいうえお カタカナ 0123456789 — ToyBox");
        preview.setForeground(Theme.TEXT);
        preview.setHorizontalAlignment(SwingConstants.LEFT);
        JPanel sample = new ARXFlexPanel().grow(preview).padding(10, 16, 18, 16);
        ARXSettingsPane.Row previewRow = ARXSettingsPane
                .row(ARXSettingsPane.Text.of("Preview"), ARXSettingsPane.Text.of("How the current settings look"), sample)
                .keywords("preview", "sample", "specimen");
        ARXSettingsPane.Section section = pane.addSection(FONTS, ARXSettingsPane.Text.of("Fonts"), ARXSettingsPane.Text
                .of("Adjust the typeface and its base size."), Icons.letter("A"));
        List<ARXSettingsPane.Row> rows = new ArrayList<>();
        rows.add(ARXSettingsPane.row(ARXSettingsPane.Text.of("Font family"), ARXSettingsPane.Text.of("Typeface to use"), family)
                .keywords("font", "typeface", "family"));
        rows.addAll(PreferenceControls.rows(settings, Set.of("fontSize")));
        rows.addAll(PreferenceControls.rows(fileList));

        ConsoleSettings console = ConsoleSettings.get();
        List<String> consoleChoices = TerminalFonts.choices();
        ARXComboBox<String> consoleFamily = new ARXComboBox<>(consoleChoices.toArray(String[]::new)).searchable("Search fonts");
        String consoleSaved = console.fontFamily.get();
        if (consoleSaved != null && !consoleSaved.isBlank() && !consoleChoices.contains(consoleSaved)) {
            // The saved face was uninstalled; fall back to the automatic choice.
            console.fontFamily.set("");
            consoleSaved = "";
        }
        consoleFamily.setSelectedItem(consoleSaved == null || consoleSaved.isBlank() ? TerminalFonts.AUTOMATIC : consoleSaved);
        consoleFamily.setFont(Theme.font(Font.PLAIN, 13));
        consoleFamily.setMinimumSize(new Dimension(240, 30));
        consoleFamily.setPreferredSize(new Dimension(240, 30));
        consoleFamily.addActionListener(event -> {
            if (consoleFamily.getSelectedItem() instanceof String chosen) {
                console.fontFamily.set(TerminalFonts.AUTOMATIC.equals(chosen) ? "" : chosen);
            }
        });
        rows.add(ARXSettingsPane
                .row(ARXSettingsPane.Text.of("Console font family"), ARXSettingsPane.Text
                        .of("Typeface used by the terminal"), consoleFamily)
                .keywords("console", "terminal", "font", "family", "typeface"));
        rows.addAll(PreferenceControls.rows(console, Set.of("fontSize")));
        rows.add(previewRow);
        section.addCard(rows);
        refreshPreview();
    }

    /** Re-renders the sample text with the configured family and size. */
    private void refreshPreview() {
        if (preview != null) {
            preview.setFont(Theme.font(Font.PLAIN, 15));
            preview.repaint();
        }
    }

    /** The file manager section: controls what the folder list shows. */
    private void filesSection() {
        FileSettings settings = FileSettings.get();
        ARXSettingsPane.Section section = pane.addSection(FILES, ARXSettingsPane.Text.of("File management"), ARXSettingsPane.Text
                .of("Choose which items appear in the file manager list."), Icons.folder());
        PreferenceControls.addRows(section, settings);
        settings.hideHidden.observe().to(value -> listener.onHiddenFilesChanged());
        settings.sizeUnit.observe().to(value -> listener.onSizeUnitsChanged());
    }

    /** Focuses the search field for the current settings section. */
    public void focusSearch() {
        if (SHORTCUTS.equals(pane.getSelected()) && shortcuts.isShowing()) {
            shortcuts.focusSearch();
        } else {
            pane.focusSearch();
        }
    }

    /** Shortcut assignments for actions across the application surfaces. */
    private void shortcutsSection() {
        ARXSettingsPane.Section section = pane.addSection(SHORTCUTS, ARXSettingsPane.Text.of("Shortcuts"), null, Icons.of("mdi:keyboard"));
        section.addContent(shortcuts, "keyboard", "keys", "shortcuts", "key bindings", "actions");
    }

    /** Shows the launcher section when opened by the launcher's config command. */
    public void showLauncherSettings() {
        pane.clearSearch();
        SwingUtilities.invokeLater(() -> pane.show(LAUNCHER));
    }

    private void launcherSection() {
        LauncherSettings settings = LauncherSettings.get();
        ARXSettingsPane.Section section = pane.addSection(LAUNCHER, ARXSettingsPane.Text.of(settings.title()), ARXSettingsPane.Text
                .of(settings.description()), Icons.search());
        List<ARXSettingsPane.Row> rows = PreferenceControls
                .rows(settings, Set.of("globalHotkey", "modifier", "key", "localHotkeyOverride",
                        "localHotkeyEnabled", "localHotkeyModifier", "localHotkeyKey", "width", "showFullPath"));
        ARXLabel hotkeyStatus = new ARXLabel();
        LauncherSettings.GLOBAL_HOTKEY_AVAILABLE.observing().to(available -> hotkeyStatus.setText(Translations.text(available
                ? "No registration conflict" : "The launcher shortcut is unavailable on this PC.")));
        rows.add(ARXSettingsPane.row(ARXSettingsPane.Text.of("Launcher shortcut status"), "", hotkeyStatus)
                .keywords("launcher", "shortcut", "hotkey", "status", "conflict"));
        ARXButton edit = new ARXButton(I
                .translate("Edit launcher folders…"), null, ARXButton.Variant.SECONDARY, () -> new LauncherFoldersDialog(SwingUtilities
                        .getWindowAncestor(this)).setVisible(true));
        rows.add(ARXSettingsPane.row(ARXSettingsPane.Text.of("Launcher scan folders"), ARXSettingsPane.Text
                .of("Choose which folders the launcher searches for applications."), edit));
        section.addCard(rows);
    }

    private void settingsSyncSection() {
        ARXSettingsPane.Section section = pane.addSection(SETTINGS_SYNC, ARXSettingsPane.Text.of("Settings sync"),
                ARXSettingsPane.Text.of("Share ToyBox settings across your devices using Google Drive."), Icons.settings());
        section.addCard(List.of(ARXSettingsPane.row(ARXSettingsPane.Text.of("Google Drive"), settingsSync.status(), settingsSync.buttons()),
                settingsSync.backgroundRow()));
    }

    public JComponent googleLoginIndicator(Runnable openSettings) {
        return settingsSync.accountIndicator(openSettings);
    }

    public void showSyncSettings() {
        pane.clearSearch();
        SwingUtilities.invokeLater(() -> pane.show(SETTINGS_SYNC));
    }

    /** The system section: update controls, app information and restart. */
    private void systemSection() {
        ARXToggle startup = new ARXToggle(false);
        WindowSettings window = WindowSettings.get();
        window.uiInspectorEnabled.observe().to(enabled -> {
            if (!enabled) {
                listener.onUiInspectorChanged(false);
            }
        });
        ARXLabel state = new ARXLabel(I.translate("Off"));
        state.setFont(Theme.font(Font.PLAIN, 12));
        state.setForeground(Theme.MUTED);
        state.setHorizontalAlignment(SwingConstants.RIGHT);
        // Reserve the width of the wider caption. Otherwise switching On/Off changes the row's
        // preferred width, which pushes the whole settings column one pixel at a time.
        String onText = Translations.text("On");
        String offText = Translations.text("Off");
        FontMetrics metrics = state.getFontMetrics(state.getFont());
        state.setPreferredSize(new Dimension(Math.max(metrics.stringWidth(onText), metrics.stringWidth(offText)) + 2, state
                .getPreferredSize().height));
        startup.addActionListener(event -> {
            state.setText(I.translate(startup.isSelected() ? "On" : "Off"));
            state.repaint();
        });
        JPanel togglePanel = new ARXFlexPanel().gap(8).spacer();
        togglePanel.add(state);
        togglePanel.add(startup);
        ARXButton check = new ARXButton(I.translate("Check now"), Icons
                .search(14, Theme.MUTED), ARXButton.Variant.SECONDARY, () -> JOptionPane
                        .showMessageDialog(this, Translations.text("Update checking is currently unavailable."), Translations.text("Update"), JOptionPane.INFORMATION_MESSAGE));
        check.setFont(Theme.font(Font.PLAIN, 12));
        ARXButton restart = new ARXButton(I.translate("Restart"), Icons
                .refresh(14, Theme.ACCENT_DARK), ARXButton.Variant.TINTED, tuatha.de.danaan.Toybox::restart);
        restart.setFont(Theme.font(Font.PLAIN, 12));
        ARXSettingsPane.Section section = pane.addSection(SYSTEM, ARXSettingsPane.Text.of("System"), ARXSettingsPane.Text
                .of("Check for updates, view application details or restart ToyBox."), Icons.settings());
        List<ARXSettingsPane.Row> rows = new ArrayList<>();
        rows.add(ARXSettingsPane
                .row(ARXSettingsPane.Text.of("Check for updates at startup"), ARXSettingsPane.Text
                        .of("Check for a newer version each time ToyBox starts."), togglePanel)
                .keywords("update", "updates", "startup", "boot"));
        rows.add(ARXSettingsPane
                .row(ARXSettingsPane.Text.of("Check for updates"), ARXSettingsPane.Text.of("Compare against the latest release"), check)
                .keywords("update", "updates", "version", "release"));
        rows.addAll(PreferenceControls.rows(window, Set.of("uiInspectorEnabled")));
        rows.addAll(PreferenceControls.rows(GcSettings.get()));
        rows.add(ARXSettingsPane
                .row(ARXSettingsPane.Text.of("Restart the application"), ARXSettingsPane.Text
                        .of("Save your changes and restart ToyBox."), restart)
                .keywords("restart", "reboot", "reload"));
        rows.add(ARXSettingsPane
                .row(ARXSettingsPane.Text.of("Application"), "", ARXSettingsPane.value("ToyBox " + tuatha.de.danaan.Toybox.VERSION + " (2026-11-24)"))
                .keywords("version", "build", "about"));
        rows.add(ARXSettingsPane.row(ARXSettingsPane.Text.of("Operating system"), "", ARXSettingsPane
                .value(System.getProperty("os.name") + " " + System.getProperty("os.arch") + " " + System.getProperty("os.version")))
                .keywords("os", "windows", "system"));
        rows.add(ARXSettingsPane.row(ARXSettingsPane.Text.of("Java runtime"), "", ARXSettingsPane.value(System.getProperty("java.version")))
                .keywords("java", "jvm", "runtime"));
        section.addCard(rows);
    }

    /** A compact close button which stays readable on top of any picture. */
    private static final class PreviewCloseButton extends JButton {
        PreviewCloseButton(Runnable action) {
            super(Icons.close(10, Color.WHITE));
            setToolTipText(Translations.text("Clear"));
            setFocusable(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder());
            addActionListener(event -> action.run());
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(new Color(0, 0, 0, 145));
                g.fillOval(1, 1, getWidth() - 2, getHeight() - 2);
            } finally {
                g.dispose();
            }
            super.paintComponent(graphics);
        }
    }

    /** A theme preview: a miniature window painted in the shades of the theme it offers. */
    private static final class ThemeTile extends JButton {
        private final Theme.ThemeInfo theme;

        private final Theme.Preview colors;

        private final ARXTextBinding textBinding = new ARXTextBinding();

        private final ARXTextBinding tipBinding = new ARXTextBinding();

        /** Paints the caption with the standard label UI, so it matches every other label. */
        private final JLabel caption = new JLabel();

        private String fullText;

        private boolean hovered;

        ThemeTile(Theme.ThemeInfo theme) {
            super(theme.name());
            this.theme = theme;
            colors = Theme.preview(theme);
            // Built-in palettes carry a translatable name; third-party themes are proper nouns.
            if (theme.builtin()) {
                textBinding.bind(I.translate(theme.name()), this::setText);
            }
            tipBinding.bind(I.translate(theme.dark() ? "Dark" : "Light"), this::refreshTip);
            setFocusable(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setHorizontalAlignment(SwingConstants.CENTER);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(160, 112));
            caption.setHorizontalAlignment(SwingConstants.CENTER);
            caption.setFocusable(false);
            caption.setOpaque(false);
            setText(theme.name());
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent event) {
                    hovered = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent event) {
                    hovered = false;
                    repaint();
                }
            });
        }

        /** The theme this tile offers. */
        Theme.ThemeInfo theme() {
            return theme;
        }

        /** Keeps the button's own text for the tooltip and mirrors it into the caption label. */
        @Override
        public void setText(String text) {
            super.setText(text);
            fullText = text;
            updateCaption();
        }

        /**
         * Matches the caption to the tile's current width and selection. Drawing the string with
         * {@code drawString} used to inherit the shape antialiasing of the miniature window, which
         * rendered CJK names noticeably lighter than labels elsewhere in the settings.
         */
        private void updateCaption() {
            // JButton's constructor calls setText before this class' fields are assigned.
            if (theme == null || fullText == null) {
                return;
            }
            int available = Math.max(0, getWidth() - 24);
            boolean selected = theme.id().equals(Theme.themeId());
            Font font = Theme.font(selected ? Font.BOLD : Font.PLAIN, 12);
            caption.setFont(font);
            caption.setForeground(Theme.TEXT);
            FontMetrics metrics = caption.getFontMetrics(font);
            String shown = fullText;
            if (metrics.stringWidth(shown) > available) {
                while (shown.length() > 1 && metrics.stringWidth(shown + "…") > available) {
                    shown = shown.substring(0, shown.length() - 1);
                }
                shown += "…";
            }
            caption.setText(shown);
            caption.setBounds(0, 0, available, 20);
        }

        /** The tooltip repeats the caption with the brightness, both in the current language. */
        private void refreshTip(String brightness) {
            super.setToolTipText(getText() + "（" + brightness + "）");
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                Object shapeHint = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                boolean selected = theme.id().equals(Theme.themeId());
                int w = getWidth();
                int h = getHeight();
                // The tile follows the live palette; the miniature window inside shows the theme on
                // offer, so the choice is legible before it is applied.
                g.setColor(Theme.SURFACE);
                g.fill(new RoundRectangle2D.Float(1, 1, w - 2, h - 2, 12, 12));
                paintMockWindow(g, w, h);
                updateCaption();
                Graphics2D text = (Graphics2D) g.create(12, h - 24, w - 24, 20);
                try {
                    // Shape antialiasing changes how Java 2D rasterises text as well. Restore what
                    // the component received so the caption matches every other label in the UI.
                    text.setRenderingHint(RenderingHints.KEY_ANTIALIASING, shapeHint == null ? RenderingHints.VALUE_ANTIALIAS_OFF
                            : shapeHint);
                    caption.paint(text);
                } finally {
                    text.dispose();
                }
                if (selected) {
                    g.setColor(Theme.ACCENT);
                    g.setStroke(new java.awt.BasicStroke(2f));
                    g.draw(new RoundRectangle2D.Float(1, 1, w - 3, h - 3, 12, 12));
                    g.fillOval(w - 30, 8, 20, 20);
                    Icons.check(12, Color.WHITE).paintIcon(this, g, w - 26, 12);
                } else {
                    g.setColor(hovered ? Theme.ACCENT_SOFT : Theme.BORDER);
                    g.setStroke(new java.awt.BasicStroke(hovered ? 2f : 1f));
                    g.draw(new RoundRectangle2D.Float(1, 1, w - 3, h - 3, 12, 12));
                }
            } finally {
                g.dispose();
            }
        }

        /** A tiny window: navigation rail, toolbar strip and a content block. */
        private void paintMockWindow(Graphics2D g, int w, int h) {
            int x = 12;
            int y = 12;
            int width = w - 24;
            int height = h - 24 - 20;
            int rail = Math.max(9, width * 18 / 100);
            int bar = Math.max(12, height * 30 / 100);
            g.setColor(colors.background());
            g.fillRoundRect(x, y, width, height, 8, 8);
            g.setColor(colors.sidebar());
            g.fillRoundRect(x + 3, y + 3, rail, height - 6, 4, 4);
            int cx = x + rail + 6;
            int cw = width - rail - 12;
            g.setColor(colors.surface());
            g.fillRoundRect(cx, y + 3, cw, bar, 4, 4);
            g.fillRoundRect(cx, y + bar + 8, cw, height - bar - 11, 4, 4);
            g.setColor(colors.accent());
            g.fillOval(cx + 6, y + (bar - 8) / 2, 8, 8);
            g.setColor(colors.text());
            g.fillRoundRect(cx + 20, y + bar / 2 - 2, Math.max(10, cw / 3), 4, 2, 2);
            g.fillRoundRect(cx + 8, y + bar + 16, Math.max(10, cw / 4), 4, 2, 2);
        }
    }
}
