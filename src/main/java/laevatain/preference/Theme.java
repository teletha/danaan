/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.preference;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.Toolkit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import javax.swing.ToolTipManager;
import javax.swing.UIDefaults;
import javax.swing.UIManager;
import javax.swing.plaf.ColorUIResource;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;
import com.formdev.flatlaf.util.UIScale;

import laevatain.component.ARXCheckBoxUI;

/**
 * The visual language of the application.
 * <p>
 * The palette is expressed with dynamic colours, so every component which received a
 * {@link Theme} colour is repainted with the new palette when the dark mode changes. FlatLaf
 * updates the standard Swing components at the same time.
 * </p>
 */
public final class Theme {

    /** The hand tuned light palette, offered as a quick pick. */
    public static final String THEME_LIGHT = "light";

    /** The hand tuned dark palette, offered as a quick pick. */
    public static final String THEME_DARK = "dark";

    /** The size the individual font calls in this application were designed around. */
    private static final int BASE_FONT_SIZE = 13;

    /** Default size of the file manager's list, independent of the general font size. */
    public static final int BASE_FILE_LIST_FONT_SIZE = 12;

    /** Default height of one file manager list row, in points at the base font size. */
    public static final int BASE_FILE_LIST_ROW_HEIGHT = 30;

    private record Palette(Color background, Color surface, Color sidebar, Color border, Color text, Color muted, Color faint, Color accent, Color accentSoft, Color accentDark, Color gold, Color danger, Color hover, Color viewer, Color viewerPanel) {
    }

    private static final Color LIGHT_BACKGROUND = new Color(0xF4F6FA);

    private static final Palette LIGHT = new Palette(LIGHT_BACKGROUND, Color.WHITE, LIGHT_BACKGROUND, new Color(0xD6DEEA), // surfaces
            new Color(0x192437), new Color(0x4E5D73), new Color(0x606E84), // text
            new Color(0x2859CB), new Color(0xDCE7FF), new Color(0x2049A7), // accent
            new Color(0x8C5808), new Color(0xB62F43), new Color(0xE3E9F3), new Color(0x0E0F11), new Color(0x1B1D20)); // neutral
                                                                                                                      // image
                                                                                                                      // viewer

    private static final Palette DARK = new Palette(new Color(0x151922), new Color(0x222834), new Color(0x1A1F2A), new Color(0x394352), new Color(0xEDF1F7), new Color(0xB0BBCE), new Color(0x9AA8BF), new Color(0x9AB8FF), new Color(0x303F64), new Color(0xC1D2FF), new Color(0xF3C36B), new Color(0xFF95A3), new Color(0x2D3544), new Color(0x0E0F11), new Color(0x1B1D20));

    private static final Color LIGHT_BUTTON_HOVER = new Color(0xC9DAFA);

    private static volatile Palette palette = LIGHT;

    private static volatile boolean dark;

    private static volatile String themeId = THEME_LIGHT;

    /** The IntelliJ themes found on the class path; populated on first use, empty without them. */
    private static List<ThemeInfo> intellijThemes;

    /**
     * A theme the user can pick: an identifier, a display name and whether it is dark. Built-ins
     * carry a short id, IntelliJ themes their look and feel class name.
     */
    public record ThemeInfo(String id, String name, boolean dark, boolean builtin) {
    }

    /** Observers notified after the active palette and look and feel have been applied. */
    private static final List<Runnable> listeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** The canvas behind page content and its toolbars and status bars. */
    public static final Color BACKGROUND = dynamic(p -> p.background);

    /** The raised background of cards and inspectors. */
    public static final Color SURFACE = dynamic(p -> p.surface);

    /** The background reserved for navigation rails and sidebars. */
    public static final Color SIDEBAR = dynamic(p -> p.sidebar);

    /** Hairline borders. */
    public static final Color BORDER = dynamic(p -> p.border);

    /** Primary text. */
    public static final Color TEXT = dynamic(p -> p.text);

    /** Secondary text. */
    public static final Color MUTED = dynamic(p -> p.muted);

    /** Faint decorative text and icons. */
    public static final Color FAINT = dynamic(p -> p.faint);

    /** The interactive accent. */
    public static final Color ACCENT = dynamic(p -> p.accent);

    /** The soft accent background used by selected rows. */
    public static final Color ACCENT_SOFT = dynamic(p -> p.accentSoft);

    /** The accent used for selected text. */
    public static final Color ACCENT_DARK = dynamic(p -> p.accentDark);

    /** Stars and favorites. */
    public static final Color GOLD = dynamic(p -> p.gold);

    /** Errors and destructive actions. */
    public static final Color DANGER = dynamic(p -> p.danger);

    /** Hover background of neutral rows. */
    public static final Color HOVER = dynamic(p -> p.hover);

    /** Repeats a palette entry with a fixed alpha, used for selection washes. */
    private static Color tint(Color base, int alpha) {
        return new Color(base.getRed(), base.getGreen(), base.getBlue(), alpha);
    }

    /**
     * The accent wash which paints a selected navigation row.
     */
    public static final Color SELECTION = dynamic(p -> p == LIGHT || p == DARK ? p.accentSoft : tint(p.accent, 80));

    /** The accent used for a tinted, secondary-emphasis button. */
    public static final Color TINT_HOVER = dynamic(p -> mix(p.accentSoft, p.accent, 0.18));

    /** The full screen viewer background. */
    public static final Color VIEWER = dynamic(p -> p.viewer);

    /** The full screen viewer's raised controls and help panel. */
    public static final Color VIEWER_PANEL = dynamic(p -> p.viewerPanel);

    private static String fontFamily;

    private static int fontSize = BASE_FONT_SIZE;

    /** Family selected from the user's language when no explicit font has been saved. */
    private static volatile String autoFontFamily;

    /** Supplies the family an automatic font selection installed, before {@link #install()}. */
    public static void autoFontFamily(String family) {
        autoFontFamily = family;
    }

    private static int fileListFontSize = BASE_FILE_LIST_FONT_SIZE;

    private static int fileListRowHeight = BASE_FILE_LIST_ROW_HEIGHT;

    private Theme() {
    }

    /**
     * Installs the persisted look and feel. An automatically selected font family is used only when
     * the user has not saved one of their own.
     */
    public static void install() {
        applySettings(ThemeSettings.get());
    }

    /** Pushes the persisted values into the live theme, font scale and look and feel. */
    public static void applySettings(ThemeSettings settings) {
        themeId = settings.theme.get();
        dark = isDarkTheme(themeId);
        palette = dark ? DARK : LIGHT;
        String saved = settings.fontFamily.get();
        fontFamily = saved == null || saved.isBlank() ? autoFontFamily != null ? autoFontFamily : detectJapaneseFont() : saved;
        fontSize = settings.fontSize.get();
        fileListFontSize = settings.fileListFontSize.get();
        fileListRowHeight = settings.fileListRowHeight.get();
        applyLookAndFeel();
    }

    private static String detectJapaneseFont() {
        Set<String> available = new HashSet<>(Arrays
                .asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        for (String candidate : new String[] {"Yu Gothic UI", "Meiryo UI", "Hiragino Sans", "Noto Sans JP", "Segoe UI"}) {
            if (available.contains(candidate)) {
                return candidate;
            }
        }
        return Font.SANS_SERIF;
    }

    /**
     * Tests whether dark mode is active.
     *
     * @return true when dark mode is active
     */
    public static boolean isDark() {
        return dark;
    }

    /**
     * Changes the application theme.
     *
     * @param value true for dark mode, false for light mode
     */
    public static void setDark(boolean value) {
        setTheme(value ? THEME_DARK : THEME_LIGHT);
    }

    /**
     * Switches between light and dark mode.
     *
     * @return true when dark mode is now active
     */
    public static boolean toggle() {
        setDark(!dark);
        return dark;
    }

    /** The identifier of the active theme: a built-in id or an IntelliJ theme class name. */
    public static String themeId() {
        return themeId;
    }

    /**
     * Registers a callback which runs after a new palette and look and feel have been applied.
     * Custom painted surfaces which cache colours, or push them into a native engine, need this
     * because a dynamic {@link Color} only resolves when the component repaints itself.
     *
     * @param listener the observer, ignored when null
     */
    public static void onChange(Runnable listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    /** Removes an observer registered with {@link #onChange(Runnable)}. */
    public static void removeOnChange(Runnable listener) {
        listeners.remove(listener);
    }

    private static void notifyChanged() {
        for (Runnable listener : listeners) {
            try {
                listener.run();
            } catch (RuntimeException e) {
                // A broken observer must not leave the whole application on the old palette.
            }
        }
    }

    /**
     * Switches to the theme with the given id and persists the choice. The look and feel goes in
     * first, so a custom theme's own defaults can supply the shades the application paints with.
     *
     * @param id an id from {@link #availableThemes()}
     */
    public static void setTheme(String id) {
        if (id == null || id.equals(themeId)) {
            return;
        }
        themeId = id;
        dark = isDarkTheme(id);
        ThemeSettings settings = ThemeSettings.get();
        settings.theme.set(id);
        settings.dark.set(dark);
    }

    /** The themes on offer: the two hand tuned palettes plus every IntelliJ theme available. */
    public static List<ThemeInfo> availableThemes() {
        List<ThemeInfo> themes = new ArrayList<>();
        themes.add(new ThemeInfo(THEME_LIGHT, "Light", false, true));
        themes.add(new ThemeInfo(THEME_DARK, "Dark", true, true));
        themes.addAll(intellijThemes());
        return themes;
    }

    /**
     * The IntelliJ themes found on the class path. Looked up reflectively, so the optional
     * flatlaf-intellij-themes artifact stays optional at build and at run time.
     */
    public static List<ThemeInfo> intellijThemes() {
        List<ThemeInfo> cached = intellijThemes;
        if (cached != null) {
            return cached;
        }
        List<ThemeInfo> found = new ArrayList<>();
        try {
            Object[] infos = (Object[]) Class.forName("com.formdev.flatlaf.intellijthemes.FlatAllIJThemes").getField("INFOS").get(null);
            for (Object info : infos) {
                if (info instanceof UIManager.LookAndFeelInfo entry) {
                    boolean isDark = (Boolean) entry.getClass().getMethod("isDark").invoke(entry);
                    found.add(new ThemeInfo(entry.getClassName(), entry.getName(), isDark, false));
                }
            }
            found.sort(java.util.Comparator.comparing(ThemeInfo::name));
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // Without the extra artifact the two built-in palettes are all there is.
        }
        intellijThemes = found;
        return found;
    }

    /** Whether the theme behind an id is dark, which picks the fallback palette and icons. */
    public static boolean isDarkTheme(String id) {
        if (THEME_DARK.equals(id)) {
            return true;
        }
        if (THEME_LIGHT.equals(id)) {
            return false;
        }
        for (ThemeInfo theme : intellijThemes()) {
            if (theme.id().equals(id)) {
                return theme.dark();
            }
        }
        return false;
    }

    /** The handful of shades that stand for a theme in the appearance picker. */
    public record Preview(Color background, Color surface, Color sidebar, Color text, Color accent) {
    }

    private static final Map<String, Preview> PREVIEWS = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The shades a theme would paint with, resolved without installing it: a look and feel hands
     * over its defaults as soon as it is constructed, so the picker can preview every theme at
     * once.
     */
    public static Preview preview(ThemeInfo theme) {
        return PREVIEWS.computeIfAbsent(theme.id(), id -> readPreview(theme, id));
    }

    private static Preview readPreview(ThemeInfo theme, String id) {
        Palette base = theme.dark() ? DARK : LIGHT;
        if (theme.builtin()) {
            return new Preview(base.background(), base.surface(), base.sidebar(), base.text(), base.accent());
        }
        try {
            if (Class.forName(id).getDeclaredConstructor().newInstance() instanceof javax.swing.LookAndFeel laf) {
                UIDefaults defaults = laf.getDefaults();
                Color background = color(defaults, "Panel.background", base.background());
                Color text = color(defaults, "Label.foreground", base.text());
                return new Preview(background, color(defaults, "List.background", base.surface()), mix(background, text, theme.dark() ? 0.05
                        : 0.035), text, color(defaults, "Component.accentColor", base.accent()));
            }
        } catch (ReflectiveOperationException | LinkageError ignored) {
        }
        return new Preview(base.background(), base.surface(), base.sidebar(), base.text(), base.accent());
    }

    private static Color color(UIDefaults defaults, String key, Color fallback) {
        Color value = defaults == null ? null : defaults.getColor(key);
        // Copy out of the UIResource: the instance belongs to a look and feel that is not
        // installed.
        return value == null ? fallback : new Color(value.getRGB(), true);
    }

    /** Instantiates the look and feel behind an id, or null when the theme is unavailable. */
    private static javax.swing.LookAndFeel createLookAndFeel(String id) {
        if (THEME_LIGHT.equals(id)) {
            return new FlatLightLaf();
        }
        if (THEME_DARK.equals(id)) {
            return new FlatDarkLaf();
        }
        try {
            if (Class.forName(id).getDeclaredConstructor().newInstance() instanceof javax.swing.LookAndFeel laf) {
                return laf;
            }
        } catch (ReflectiveOperationException | LinkageError ignored) {
        }
        return null;
    }

    /**
     * Reads the application's shades from the freshly installed look and feel, so rails, cards and
     * hairlines follow the chosen theme instead of the hand tuned palette. Colours are copied out
     * of
     * the look and feel defaults: UIResource instances belong to the previous theme.
     */
    private static Palette readPalette(Palette base, boolean isDark) {
        Color background = uiColor("Panel.background", base.background);
        Color text = uiColor("Label.foreground", base.text);
        Color muted = uiColor("Label.disabledForeground", base.muted);
        Color accent = uiColor("Component.accentColor", base.accent);
        return new Palette(background, uiColor("List.background", base.surface), mix(background, text, isDark ? 0.05
                : 0.035), uiColor("Component.borderColor", base.border), text, muted, mix(muted, background, 0.45), accent, mix(accent, background, isDark
                        ? 0.78
                        : 0.86), isDark ? mix(accent, Color.WHITE, 0.25)
                                : mix(accent, Color.BLACK, 0.18), base.gold, base.danger, mix(background, text, isDark ? 0.14
                                        : 0.09), base.viewer, base.viewerPanel);
    }

    private static Color uiColor(String key, Color fallback) {
        Color value = UIManager.getColor(key);
        return value == null ? fallback : new Color(value.getRGB(), true);
    }

    private static void applyLookAndFeel() {
        javax.swing.LookAndFeel theme = createLookAndFeel(themeId);
        if (theme == null) {
            themeId = dark ? THEME_DARK : THEME_LIGHT;
            theme = createLookAndFeel(themeId);
        }
        dark = isDarkTheme(themeId);
        FlatLaf.setup(theme);
        // Tooltips should appear quickly enough to feel responsive during scanning and browsing,
        // and stay long enough to read paths and explanations without the pointer moving.
        ToolTipManager.sharedInstance().setInitialDelay(500);
        ToolTipManager.sharedInstance().setReshowDelay(1_000);
        ToolTipManager.sharedInstance().setDismissDelay(10_000);
        Palette base = dark ? DARK : LIGHT;
        boolean builtin = THEME_LIGHT.equals(themeId) || THEME_DARK.equals(themeId);
        palette = builtin ? base : readPalette(base, dark);
        Color primary = builtin && dark ? new Color(0x365EC2) : ACCENT;
        Color primaryHover = builtin && dark ? new Color(0x3C66CC) : ACCENT_DARK;
        if (builtin) {
            applyBuiltinColors(UIManager.getLookAndFeelDefaults(), base, primary, primaryHover);
            if (!dark) {
                UIManager.getLookAndFeelDefaults().put(Key.BUTTON_NEUTRAL_RESTING_CONTRAST, 1.07);
                UIManager.getLookAndFeelDefaults().put(Key.BUTTON_NEUTRAL_HOVER_CONTRAST, 1.18);
            }
        }
        UIManager.put(Key.TOGGLE_ON, builtin ? (dark ? new Color(0x4A74D9) : base.accent) : null);
        UIManager.put(Key.TOGGLE_OFF, builtin ? (dark ? new Color(0x74829A) : base.faint) : null);
        UIManager.put("Component.arc", 10);
        UIManager.put("Button.arc", 10);
        UIManager.put("TextComponent.arc", 10);
        // FlatLaf scales these values with the display, so keep the logical gap here.
        UIManager.put("CheckBox.iconTextGap", 8);
        UIManager.put("RadioButton.iconTextGap", 8);
        UIManager.put("CheckBoxUI", ARXCheckBoxUI.class.getName());
        UIManager.put("TitlePane.iconSize", new Dimension(20, 20));
        UIManager.put("ScrollBar.width", 8);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.showButtons", false);
        UIManager.put("ScrollBar.trackArc", 999);
        // FlatLaf paints toolbar buttons with its own toolbar hover colour. Point both that key and
        // the ARX blended hover at the same shade derived from the sidebar background. These are
        // dynamic colours, so components which captured them while being built still follow a
        // later light/dark switch instead of freezing the palette of their birth.
        UIManager.put("ToolBar.background", SIDEBAR);
        Color hover = dynamic(Theme::buttonHover);
        UIManager.put("Button.toolbar.hoverBackground", hover);
        UIManager.put("Button.toolbar.hoverForeground", TEXT);
        UIManager.put(Key.BUTTON_HOVER_BACKGROUND, hover);
        UIManager.put("SplitPane.dividerSize", 1);
        UIManager.put("Table.showHorizontalLines", false);
        UIManager.put("Component.focusColor", ACCENT);
        UIManager.put("Button.defaultBackground", primary);
        UIManager.put("Button.defaultForeground", Color.WHITE);
        UIManager.put("Button.defaultHoverBackground", primaryHover);
        UIManager.put("Button.defaultHoverForeground", Color.WHITE);
        // A softer accent role for emphasized-but-not-primary actions (see ARXButton.TINTED).
        UIManager.put(Key.BUTTON_TINTED_BACKGROUND, ACCENT_SOFT);
        UIManager.put(Key.BUTTON_TINTED_HOVER_BACKGROUND, TINT_HOVER);
        UIManager.put(Key.BUTTON_TINTED_FOREGROUND, ACCENT_DARK);
        UIManager.put(Key.BUTTON_TINTED_HOVER_FOREGROUND, builtin ? ACCENT_DARK : ACCENT);
        // Toggle buttons reuse the navigation list's selection wash: enough colour to read as
        // active, but light enough that the normal text colour keeps strong contrast.
        UIManager.put(Key.BUTTON_SELECTED_BACKGROUND, SELECTION);
        UIManager.put(Key.BUTTON_SELECTED_HOVER_BACKGROUND, SELECTION);
        UIManager.put(Key.BUTTON_SELECTED_FOREGROUND, TEXT);
        // Buttons and the controls aligned with them share one padding. A real Insets instance is
        // required here: UIManager.getInsets() ignores a plain string and leaves no value to read.
        UIManager.put(Key.BUTTON_PADDING, new Insets(7, 6, 7, 6));
        UIManager.put("Component.selectionBackground", ACCENT_SOFT);
        UIManager.put("Component.selectionForeground", TEXT);
        UIManager.put("defaultFont", font(Font.PLAIN, 13));
        // Give context-menu rows a little more breathing room. These must be real Insets
        // instances: a plain String would make UIManager.getInsets() return null and drop the
        // margin entirely. Vertical 3->4 adds 2px per row; horizontal spacing is untouched.
        Insets menuMargin = new Insets(6, 6, 6, 6);
        UIManager.put("MenuItem.margin", menuMargin);
        UIManager.put("CheckBoxMenuItem.margin", menuMargin);
        UIManager.put("RadioButtonMenuItem.margin", menuMargin);
        UIManager.put("Menu.margin", menuMargin);
        // Keep the contrasting hover shade at the same opacity as the popup background.
        Color menuHover = tint(mix(uiColor("PopupMenu.background", SURFACE), TEXT, 0.18), Math.round(255 * 0.65f));
        UIManager.put("MenuItem.selectionBackground", menuHover);
        UIManager.put("MenuItem.selectionForeground", TEXT);
        UIManager.put("Menu.selectionBackground", menuHover);
        UIManager.put("Menu.selectionForeground", TEXT);
        UIManager.put("CheckBoxMenuItem.selectionBackground", menuHover);
        UIManager.put("CheckBoxMenuItem.selectionForeground", TEXT);
        UIManager.put("RadioButtonMenuItem.selectionBackground", menuHover);
        UIManager.put("RadioButtonMenuItem.selectionForeground", TEXT);
        // The ARX components read their palette and type scale from these keys instead of
        // importing this class, so laevatain stays reusable outside Danaan while still following
        // every light/dark switch and font change.
        UIManager.put(Key.BACKGROUND, BACKGROUND);
        UIManager.put(Key.SURFACE, SURFACE);
        UIManager.put(Key.NAV_BACKGROUND, SIDEBAR);
        UIManager.put(Key.HAIRLINE, BORDER);
        UIManager.put(Key.TEXT, TEXT);
        UIManager.put(Key.TEXT_MUTED, MUTED);
        UIManager.put(Key.SELECTION, SELECTION);
        UIManager.put(Key.HOVER, HOVER);
        UIManager.put(Key.FONT_TITLE, font(Font.BOLD, 19));
        UIManager.put(Key.FONT_GROUP, font(Font.BOLD, 13));
        UIManager.put(Key.FONT_SUBTITLE, font(Font.PLAIN, 12));
        UIManager.put(Key.FONT_LABEL, font(Font.PLAIN, 13));
        UIManager.put(Key.FONT_HINT, font(Font.PLAIN, 11));
        UIManager.put(Key.FONT_VALUE, font(Font.PLAIN, 12));
        UIManager.put(Key.FONT_ROW, font(Font.PLAIN, 13));
        UIManager.put(Key.FONT_ANNOTATION, font(Font.PLAIN, 11));
        // One logical size for every navigation row icon, shared by ARXNavList and the folder list.
        // Icons apply the display scale themselves, so the value here stays unscaled.
        UIManager.put(Key.NAV_ICON_SIZE, 15);
        UIManager.put(Key.FONT_SECTION, font(Font.BOLD, 11));
        FlatLaf.updateUI();
        // Dynamic colours already resolve per paint, but owners which cache a palette or copy it
        // into a native engine only see the change through this notification.
        notifyChanged();
    }

    /** Gives standard Swing controls the same colours as the built-in ARX palette. */
    private static void applyBuiltinColors(UIDefaults defaults, Palette p, Color primary, Color primaryHover) {
        Color controlBorder = mix(p.border, p.faint, 0.18);
        Color tableDivider = mix(p.surface, p.border, 0.55);
        putColors(defaults, p.background, "Panel.background", "Viewport.background", "ScrollPane.background", "MenuBar.background", "TitlePane.background", "TitlePane.inactiveBackground", "ScrollBar.track");
        putColors(defaults, p.surface, "TextField.background", "FormattedTextField.background", "PasswordField.background", "TextArea.background", "ComboBox.background", "ComboBox.buttonBackground", "ComboBox.buttonEditableBackground", "Spinner.background", "Spinner.buttonBackground", "List.background", "Table.background", "Tree.background", "Tree.textBackground", "PopupMenu.background", "OptionPane.background", "ToolTip.background");
        putColors(defaults, p == LIGHT ? new Color(0xEFF3F9) : p.surface, "Button.background");
        putColors(defaults, p.sidebar, "TableHeader.background");
        putColors(defaults, p.text, "Label.foreground", "Button.foreground", "TextField.foreground", "FormattedTextField.foreground", "PasswordField.foreground", "TextArea.foreground", "ComboBox.foreground", "Spinner.foreground", "List.foreground", "Table.foreground", "TableHeader.foreground", "Tree.foreground", "Tree.textForeground", "CheckBox.foreground", "RadioButton.foreground", "Menu.foreground", "MenuItem.foreground", "CheckBoxMenuItem.foreground", "RadioButtonMenuItem.foreground", "TitlePane.foreground", "ToolTip.foreground", "OptionPane.messageForeground");
        putColors(defaults, p.muted, "TextField.placeholderForeground", "TitlePane.inactiveForeground", "ComboBox.buttonArrowColor", "Spinner.buttonArrowColor");
        putColors(defaults, p.border, "PopupMenu.borderColor", "Separator.foreground");
        putColors(defaults, tableDivider, "Table.gridColor", "TableHeader.separatorColor", "TableHeader.bottomSeparatorColor");
        putColors(defaults, controlBorder, "Component.borderColor", "Button.borderColor", "ComboBox.buttonSeparatorColor", "Spinner.buttonSeparatorColor");
        putColors(defaults, p.faint, "CheckBox.icon.borderColor", "RadioButton.icon.borderColor", "ScrollBar.thumb");
        putColors(defaults, p.muted, "ScrollBar.hoverThumbColor", "ScrollBar.pressedThumbColor");
        putColors(defaults, p.accent, "Component.accentColor", "Component.linkColor", "Component.focusedBorderColor", "Button.focusedBorderColor", "Button.hoverBorderColor");
        putColors(defaults, p.danger, "Component.error.borderColor", "Component.error.focusedBorderColor");
        putColors(defaults, buttonHover(p), "Button.hoverBackground");
        putColors(defaults, p.hover, "Button.focusedBackground", "ProgressBar.background");
        putColors(defaults, p.accentSoft, "Button.pressedBackground", "Button.toolbar.pressedBackground", "Button.toolbar.selectedBackground", "Button.selectedBackground");
        putColors(defaults, p.text, "ProgressBar.selectionBackground");
        putColors(defaults, primary, "Button.default.background", "Button.default.borderColor", "ProgressBar.foreground",
                "CheckBox.icon.selectedBackground", "CheckBox.icon.selectedBorderColor",
                "CheckBox.icon.focusedSelectedBackground", "CheckBox.icon.focusedSelectedBorderColor",
                "RadioButton.icon.selectedBackground", "RadioButton.icon.selectedBorderColor",
                "RadioButton.icon.focusedSelectedBackground", "RadioButton.icon.focusedSelectedBorderColor");
        putColors(defaults, primaryHover, "Button.default.hoverBackground", "Button.default.focusedBackground", "Button.default.pressedBackground", "Button.default.hoverBorderColor", "Button.default.focusedBorderColor",
                "CheckBox.icon.hoverSelectedBackground", "CheckBox.icon.hoverSelectedBorderColor",
                "CheckBox.icon.pressedSelectedBackground", "CheckBox.icon.pressedSelectedBorderColor",
                "RadioButton.icon.hoverSelectedBackground", "RadioButton.icon.hoverSelectedBorderColor",
                "RadioButton.icon.pressedSelectedBackground", "RadioButton.icon.pressedSelectedBorderColor");
        putColors(defaults, Color.WHITE, "Button.default.foreground", "CheckBox.icon.checkmarkColor",
                "CheckBox.icon.focusedCheckmarkColor", "CheckBox.icon.hoverCheckmarkColor",
                "CheckBox.icon.pressedCheckmarkColor", "RadioButton.icon.checkmarkColor",
                "RadioButton.icon.focusedCheckmarkColor", "RadioButton.icon.hoverCheckmarkColor",
                "RadioButton.icon.pressedCheckmarkColor", "ProgressBar.selectionForeground");
        for (String control : List.of("List", "Table", "Tree")) {
            putColors(defaults, p.accentSoft, control + ".selectionBackground");
            putColors(defaults, p.hover, control + ".selectionInactiveBackground");
            putColors(defaults, p.text, control + ".selectionForeground", control + ".selectionInactiveForeground");
        }
        for (String control : List.of("TextField", "FormattedTextField", "PasswordField", "TextArea")) {
            putColors(defaults, p.accentSoft, control + ".selectionBackground");
            putColors(defaults, p.text, control + ".selectionForeground", control + ".caretForeground");
        }
    }

    private static void putColors(UIDefaults defaults, Color color, String... keys) {
        ColorUIResource resource = new ColorUIResource(color);
        for (String key : keys) {
            defaults.put(key, resource);
        }
    }

    private static Color buttonHover(Palette palette) {
        if (palette == LIGHT) {
            return LIGHT_BUTTON_HOVER;
        }
        return palette == DARK ? palette.hover : hoverShade(palette.sidebar);
    }

    /**
     * Returns the application font.
     *
     * @param style the font style
     * @param size the point size
     * @return a font which can render Japanese
     */
    public static Font font(int style, int size) {
        int scaled = Math.max(8, Math.round(size * (float) fontSize / BASE_FONT_SIZE));
        return new Font(fontFamily, style, scaled);
    }

    /**
     * The height an ARX button with the given font prefers under the active theme. Sibling controls
     * use this to share the button's vertical rhythm without pinning a pixel height that would
     * break when the font or theme changes. The active theme must publish its padding under
     * {@link Key#BUTTON_PADDING}.
     */
    public static int buttonHeight(Font font) {
        FontMetrics metrics = Toolkit.getDefaultToolkit().getFontMetrics(font);
        Insets padding = UIManager.getInsets(Key.BUTTON_PADDING);
        // FlatLineBorder scales its insets with the display scale, so do the same here.
        return metrics.getHeight() + UIScale.scale(padding.top) + UIScale.scale(padding.bottom);
    }

    /**
     * Gives a control this button's height, unless the caller pinned an explicit size.
     *
     * @param size the control's own preferred or minimum size
     * @param explicit whether the caller set that size explicitly
     * @param font the font the control renders with
     */
    public static Dimension withButtonHeight(Dimension size, boolean explicit, Font font) {
        if (!explicit) {
            size.height = buttonHeight(font);
        }
        return size;
    }

    /** Returns the configured font family. */
    public static String fontFamily() {
        return fontFamily;
    }

    /** Returns the configured base font size. */
    public static int fontSize() {
        return fontSize;
    }

    /** Returns the configured file list font size. */
    public static int fileListFontSize() {
        return fileListFontSize;
    }

    /** Returns the file list font, scaled with the application's base size. */
    public static Font fileListFont() {
        return font(Font.PLAIN, fileListFontSize);
    }

    /** Changes the file list font size and persists the choice. */
    public static void setFileListFontSize(int size) {
        fileListFontSize = Math.max(8, Math.min(28, size));
        ThemeSettings.get().fileListFontSize.set(fileListFontSize);
    }

    /** Returns the configured file list row height. */
    public static int fileListRowHeight() {
        return fileListRowHeight;
    }

    /** Returns the row height scaled with the application's base font size. */
    public static int scaledFileListRowHeight() {
        return Math.max(16, Math.round(fileListRowHeight * (float) fontSize / BASE_FONT_SIZE));
    }

    /** Changes the file list row height and persists the choice. */
    public static void setFileListRowHeight(int height) {
        fileListRowHeight = Math.max(20, Math.min(80, height));
        ThemeSettings.get().fileListRowHeight.set(fileListRowHeight);
    }

    /** Lists font families available on this system. */
    public static String[] availableFontFamilies() {
        return GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
    }

    /** Changes the font family and/or base size and persists the choice. */
    public static void setFont(String family, int size) {
        String chosen = family == null || family.isBlank() ? fontFamily : family;
        int chosenSize = Math.max(8, Math.min(28, size));
        fontFamily = chosen;
        fontSize = chosenSize;
        ThemeSettings settings = ThemeSettings.get();
        settings.fontFamily.set(chosen);
        settings.fontSize.set(chosenSize);
    }

    /** Rebuilds component fonts after a family/size change, preserving each component's scale. */
    public static void scaleFonts(java.awt.Component component, float ratio) {
        if (component == null) {
            return;
        }
        Font font = component.getFont();
        if (font != null) {
            int size = Math.max(8, Math.round(font.getSize2D() * ratio));
            component.setFont(new Font(fontFamily, font.getStyle(), size));
        }
        if (component instanceof java.awt.Container container) {
            for (java.awt.Component child : container.getComponents()) {
                scaleFonts(child, ratio);
            }
        }
        if (component instanceof javax.swing.JComponent jcomponent) {
            jcomponent.revalidate();
            jcomponent.repaint();
        }
    }

    /**
     * Blends two colours at call time.
     *
     * @param first the first colour
     * @param second the second colour
     * @param ratio 0 for the first colour, 1 for the second
     * @return the mixed colour
     */
    public static Color mix(Color first, Color second, double ratio) {
        double value = Math.max(0, Math.min(1, ratio));
        return new Color((int) Math.round(first.getRed() * (1 - value) + second.getRed() * value), (int) Math
                .round(first.getGreen() * (1 - value) + second.getGreen() * value), (int) Math
                        .round(first.getBlue() * (1 - value) + second.getBlue() * value));
    }

    /** Darkens a light base slightly and lightens a dark one, keeping its hue and saturation. */
    public static Color hoverShade(Color base) {
        float[] hsb = Color.RGBtoHSB(base.getRed(), base.getGreen(), base.getBlue(), null);
        float brightness = (base.getRed() * 0.299f + base.getGreen() * 0.587f + base.getBlue() * 0.114f) / 255f;
        float delta = brightness > 0.5f ? -0.06f : 0.12f;
        float value = Math.max(0f, Math.min(1f, hsb[2] + delta));
        Color derived = new Color(Color.HSBtoRGB(hsb[0], hsb[1], value));
        return new Color(derived.getRed(), derived.getGreen(), derived.getBlue(), base.getAlpha());
    }

    private static Color dynamic(Function<Palette, Color> selector) {
        return new DynamicColor(selector);
    }

    /**
     * A colour which resolves against the active palette every time it is painted.
     */
    private static final class DynamicColor extends Color {

        private final Function<Palette, Color> selector;

        private DynamicColor(Function<Palette, Color> selector) {
            super(0);
            this.selector = selector;
        }

        private Color resolve() {
            return selector.apply(palette);
        }

        @Override
        public int getRGB() {
            return resolve().getRGB();
        }

        @Override
        public int getRed() {
            return resolve().getRed();
        }

        @Override
        public int getGreen() {
            return resolve().getGreen();
        }

        @Override
        public int getBlue() {
            return resolve().getBlue();
        }

        @Override
        public int getAlpha() {
            return resolve().getAlpha();
        }

        @Override
        public int getTransparency() {
            return resolve().getTransparency();
        }

        @Override
        public Color brighter() {
            return resolve().brighter();
        }

        @Override
        public Color darker() {
            return resolve().darker();
        }

        @Override
        public String toString() {
            return resolve().toString();
        }
    }

    /**
     * UIManager keys published by the ARX look and feel. The host writes these defaults and ARX
     * components read them back; keeping the names here avoids
     * string literals scattered across the UI code.
     */
    public static final class Key {

        private Key() {
        }

        public static final String BACKGROUND = "ARX.background";

        public static final String SURFACE = "ARX.surface";

        public static final String NAV_BACKGROUND = "ARX.navBackground";

        public static final String HAIRLINE = "ARX.hairline";

        public static final String TEXT = "ARX.text";

        public static final String TEXT_MUTED = "ARX.textMuted";

        public static final String SELECTION = "ARX.selection";

        public static final String HOVER = "ARX.hover";

        public static final String TOGGLE_ON = "ARXToggle.onBackground";

        public static final String TOGGLE_OFF = "ARXToggle.offBackground";

        public static final String FONT_TITLE = "ARX.font.title";

        public static final String FONT_GROUP = "ARX.font.group";

        public static final String FONT_SUBTITLE = "ARX.font.subtitle";

        public static final String FONT_LABEL = "ARX.font.label";

        public static final String FONT_HINT = "ARX.font.hint";

        public static final String FONT_VALUE = "ARX.font.value";

        public static final String FONT_ROW = "ARX.font.row";

        public static final String FONT_ANNOTATION = "ARX.font.annotation";

        public static final String FONT_SECTION = "ARX.font.section";

        public static final String NAV_ICON_SIZE = "ARX.navIconSize";

        /** The Insets shared by ARX buttons and the controls aligned to their height. */
        public static final String BUTTON_PADDING = "ARXButton.padding";

        public static final String BUTTON_HOVER_BACKGROUND = "ARXButton.hoverBackground";

        public static final String BUTTON_NEUTRAL_RESTING_CONTRAST = "ARXButton.neutralRestingContrast";

        public static final String BUTTON_NEUTRAL_HOVER_CONTRAST = "ARXButton.neutralHoverContrast";

        public static final String BUTTON_TINTED_BACKGROUND = "ARXButton.tintedBackground";

        public static final String BUTTON_TINTED_HOVER_BACKGROUND = "ARXButton.tintedHoverBackground";

        public static final String BUTTON_TINTED_FOREGROUND = "ARXButton.tintedForeground";

        public static final String BUTTON_TINTED_HOVER_FOREGROUND = "ARXButton.tintedHoverForeground";

        public static final String BUTTON_SELECTED_BACKGROUND = "ARXButton.selectedBackground";

        public static final String BUTTON_SELECTED_HOVER_BACKGROUND = "ARXButton.selectedHoverBackground";

        public static final String BUTTON_SELECTED_FOREGROUND = "ARXButton.selectedForeground";
    }
}
