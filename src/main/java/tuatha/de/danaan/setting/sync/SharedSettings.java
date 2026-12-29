/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.setting.sync;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import kiss.I;
import laevatain.component.ARXToast;
import laevatain.preference.Preferences;
import laevatain.preference.Preferences.Preference;
import laevatain.preference.Theme;
import laevatain.preference.ThemeSettings;
import laevatain.util.Language;
import tuatha.de.danaan.action.DanaanActions;
import tuatha.de.danaan.launcher.LauncherWindow;
import tuatha.de.danaan.setting.ConsoleSettings;
import tuatha.de.danaan.setting.FileListSettings;
import tuatha.de.danaan.setting.FileSettings;
import tuatha.de.danaan.setting.GoogleSyncSettings;
import tuatha.de.danaan.setting.LauncherSettings;
import tuatha.de.danaan.setting.NotificationSettings;

enum SharedSettings {
    THEME("theme", "Theme", () -> ThemeSettings.get().theme.get(), value -> {
        Theme.setTheme(value);
        ThemeSettings.get().store();
    }, value -> Theme.availableThemes().stream().anyMatch(theme -> theme.id().equals(value))),

    LANGUAGE("language", "Display language", () -> Objects.toString(Language.get().language.get(), ""), value -> {
        Language.get().language.set(value);
        if (value.isEmpty()) {
            Locale system = Locale.getDefault();
            String tag = system.toLanguageTag();
            String code = Language.SUPPORTS.stream().map(Language.Supported::code)
                    .filter(tag::equalsIgnoreCase).findFirst().orElse(system.getLanguage());
            I.Lang.set(code);
        }
        Language.get().store();
    }, value -> value.isEmpty() || Language.SUPPORTS.stream().anyMatch(language -> language.code().equals(value))),

    FONT_SIZE("font-size", "Font size", ThemeSettings::get, settings -> settings.fontSize, 8, 28),

    FILE_FONT_SIZE("file-list-font-size", "File list font size", FileListSettings::get, settings -> settings.fileListFontSize, 8, 28),

    FILE_ROW_HEIGHT("file-list-row-height", "File list row height", FileListSettings::get, settings -> settings.fileListRowHeight, 20, 80),

    FILE_HIDE_HIDDEN("file-hide-hidden", "Hide hidden files", FileSettings::get, settings -> settings.hideHidden),
    FILE_SIZE_UNIT("file-size-unit", "File size units", FileSettings::get, settings -> settings.sizeUnit, FileSettings.SizeUnit.class),
    FILE_CLICK_ACTIVATION("file-click-activation", "Home and folder opening",
            FileSettings::get, settings -> settings.clickActivation, FileSettings.ClickActivation.class),

    CONSOLE_FONT_SIZE("console-font-size", "Console font size", ConsoleSettings::get, settings -> settings.fontSize, 6, 48),
    CONSOLE_OPACITY_LIGHT("console-opacity-light", "Console background opacity (light)",
            ConsoleSettings::get, settings -> settings.backgroundOpacityLight, 0, 100),
    CONSOLE_OPACITY_DARK("console-opacity-dark", "Console background opacity (dark)",
            ConsoleSettings::get, settings -> settings.backgroundOpacityDark, 0, 100),
    CONSOLE_FIT_LIGHT("console-fit-light", "Console background fit (light)",
            ConsoleSettings::get, settings -> settings.backgroundFitLight, ConsoleSettings.Fit.class),
    CONSOLE_FIT_DARK("console-fit-dark", "Console background fit (dark)",
            ConsoleSettings::get, settings -> settings.backgroundFitDark, ConsoleSettings.Fit.class),
    CONSOLE_POSITION_LIGHT("console-position-light", "Console background position (light)",
            ConsoleSettings::get, settings -> settings.backgroundPositionLight, ConsoleSettings.Position.class),
    CONSOLE_POSITION_DARK("console-position-dark", "Console background position (dark)",
            ConsoleSettings::get, settings -> settings.backgroundPositionDark, ConsoleSettings.Position.class),

    NOTIFICATION_DURATION("notification-duration", "Display duration", NotificationSettings::get, settings -> settings.timeoutSeconds, 0, 60),
    NOTIFICATION_MAX("notification-max", "Maximum notices", NotificationSettings::get, settings -> settings.max, 1, 10),
    NOTIFICATION_GAP("notification-gap", "Notification gap", NotificationSettings::get, settings -> settings.gap, 0, 40),
    NOTIFICATION_CORNER("notification-corner", "Notification area",
            NotificationSettings::get, settings -> settings.corner, ARXToast.Corner.class),
    NOTIFICATION_LOCATION("notification-location", "Notification location",
            NotificationSettings::get, settings -> settings.location, ARXToast.Display.class),
    NOTIFICATION_TERMINAL("notification-terminal", "Terminal notifications", NotificationSettings::get, settings -> settings.terminal),
    NOTIFICATION_WHILE_FOCUSED("notification-while-focused", "Notify while focused", NotificationSettings::get, settings -> settings.always),

    SHORTCUTS("shortcut-profile", "Shortcuts", DanaanActions::shortcutProfile, DanaanActions::applyShortcutProfile,
            DanaanActions::validShortcutProfile),

    GLOBAL_HOTKEY("windows-launcher-hotkey", "Global launcher shortcut", LauncherSettings::globalHotkeyProfile,
            LauncherSettings::applyGlobalHotkeyProfile, LauncherSettings::validGlobalHotkeyProfile),

    CONSOLE_BACKGROUND_LIGHT("console-background-light-v1", "Console background (light)", settings -> settings.backgroundImageLight),
    CONSOLE_BACKGROUND_DARK("console-background-dark-v1", "Console background (dark)", settings -> settings.backgroundImageDark);

    static final List<SharedSettings> ALL = List.of(values());

    final String key;
    final String label;
    final Supplier<String> read;
    final Consumer<String> apply;
    final Predicate<String> valid;

    SharedSettings(String key, String label, Supplier<String> read, Consumer<String> apply, Predicate<String> valid) {
        this.key = key;
        this.label = label;
        this.read = read;
        this.apply = apply;
        this.valid = valid;
    }

    boolean isBackground() {
        return this == CONSOLE_BACKGROUND_LIGHT || this == CONSOLE_BACKGROUND_DARK;
    }

    boolean enabled() {
        return switch (this) {
        case GLOBAL_HOTKEY -> LauncherWindow.supported();
        case CONSOLE_BACKGROUND_LIGHT, CONSOLE_BACKGROUND_DARK -> GoogleSyncSettings.get().syncBackgroundImages.get();
        default -> true;
        };
    }

    private SharedSettings(String key, String label, Function<ConsoleSettings, Preference<String>> field) {
        this(key, label, () -> field.apply(ConsoleSettings.get()).get(), source -> {
            ConsoleSettings settings = ConsoleSettings.get();
            field.apply(settings).set(source);
            settings.store();
        }, BackgroundAssets::valid);
    }

    private <P extends Preferences> SharedSettings(String key, String label, Supplier<P> owner,
            Function<P, Preference<Integer>> field, int min, int max) {
        this(key, label, owner, field, Object::toString, value -> {
            int number = Integer.parseInt(value);
            if (number < min || number > max) {
                throw new IllegalArgumentException("Setting outside the allowed range");
            }
            return number;
        });
    }

    private <P extends Preferences> SharedSettings(String key, String label, Supplier<P> owner,
            Function<P, Preference<Boolean>> field) {
        this(key, label, owner, field, Object::toString, Boolean::valueOf);
    }

    private <P extends Preferences, E extends Enum<E>> SharedSettings(String key, String label, Supplier<P> owner,
            Function<P, Preference<E>> field, Class<E> type) {
        this(key, label, owner, field, Enum::name, value -> Enum.valueOf(type, value));
    }

    private <P extends Preferences, V> SharedSettings(String key, String label, Supplier<P> owner,
            Function<P, Preference<V>> field, Function<V, String> encode, Function<String, V> decode) {
        this(key, label, () -> encode.apply(field.apply(owner.get()).get()), value -> {
            P settings = owner.get();
            field.apply(settings).set(decode.apply(value));
            settings.store();
        }, value -> {
            try {
                return encode.apply(decode.apply(value)).equals(value);
            } catch (IllegalArgumentException e) {
                return false;
            }
        });
    }
}
