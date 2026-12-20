/*
 * Copyright (C) 2026 The ARX Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.util;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

import kiss.Disposable;
import kiss.I;
import kiss.Signal;
import kiss.Variable;
import laevatain.preference.Preferences;

/**
 * The localisation bridge for ARX components.
 * <p>
 * Interface text follows the language held in {@link I#Lang}. Applications can provide their own
 * translations, with the kit's bundled strings available even outside the host application.
 * </p>
 */
public class Language extends Preferences {

    private static final ResourceBundle.Control BUNDLE_CONTROL = ResourceBundle.Control
            .getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES);

    /** A language the interface can be shown in. */
    public record Supported(String code, String name) {
    }

    /**
     * The offered languages. Their names are written in their own language, the way every operating
     * system lists them, so a bad translation can never hide the option the user is looking for.
     * The first entry is the language the source sentences are written in.
     */
    public static final List<Supported> SUPPORTS = List
            .of(new Supported("en", "English"), new Supported("ja", "日本語"), new Supported("ko", "한국어"), new Supported("zh-CN", "简体中文"), new Supported("zh-TW", "繁體中文"), new Supported("de", "Deutsch"), new Supported("fr", "Français"), new Supported("es", "Español"), new Supported("it", "Italiano"), new Supported("pt", "Português"), new Supported("ru", "Русский"), new Supported("nl", "Nederlands"));

    /** Empty means the system language, until the user picks one. */
    public final Preference<String> language = initialize("")
            .label("Display language")
            .description("Menus, buttons and messages are shown in the selected language.")
            .keywords("language", "locale", "translation", "translate")
            .options(options());

    Language() {
        title("Language");
        description("Pick the language of the interface.");
        language.observing().to(code -> {
            if (code != null && !code.isBlank()) {
                I.Lang.set(code);
            }
        });
    }

    private static Map<String, String> options() {
        Map<String, String> values = new LinkedHashMap<>();
        for (Supported supported : SUPPORTS) {
            values.put(supported.code(), supported.name());
        }
        return values;
    }

    public static Language get() {
        return Preferences.of(Language.class);
    }

    /** Translates a caption and keeps it up to date as the interface language changes. */
    public static Variable<String> translate(String source, Object... arguments) {
        return translate(null, source, arguments);
    }

    /** Translates a caption with a subscription tied to the caller's lifetime. */
    public static Variable<String> translate(Disposable disposer, String source, Object... arguments) {
        Variable<String> text = Variable.of(I.express(source, I.list(arguments)));
        I.Lang.observing().switchMap(code -> {
            if ("en".equals(code)) {
                return I.signal(I.express(source, I.list(arguments)));
            }
            Locale locale = Locale.forLanguageTag(code);
            String pattern = bundledText("translate", locale, source);
            if (pattern == null) {
                pattern = bundledText("laevatain.translate", locale, source);
            }
            if (pattern != null) {
                return I.signal(I.express(pattern, I.list(arguments)));
            }
            return new Signal<String>((observer, subscription) ->
                    I.translate(subscription, source, arguments).observing().to(observer, subscription));
        }).to(text::set, disposer);
        return text;
    }

    private static String bundledText(String bundle, Locale locale, String source) {
        try {
            return ResourceBundle.getBundle(bundle, locale, BUNDLE_CONTROL).getString(source);
        } catch (MissingResourceException e) {
            return null;
        }
    }

    /** Switches the interface language, remembers the choice and notifies the listeners. */
    public static void install() {
        install(language());
    }

    /** Switches the interface language, remembers the choice and notifies the listeners. */
    public static void install(String code) {
        if (code == null) {
            return;
        }
        get().language.set(code);
        I.Lang.set(code);
    }

    /** The active language code, in the form the translation service expects. */
    public static String language() {
        String saved = get().language.get();
        return saved == null || saved.isBlank() ? I.Lang.get() : saved;
    }

    /** The name of a language code as that language writes it, e.g. Français for {@code fr}. */
    public static String name(String code) {
        for (Supported language : SUPPORTS) {
            if (language.code().equals(code)) {
                return language.name();
            }
        }
        return code;
    }

    /** The locale matching the active language, for dates, numbers and collation. */
    public static Locale locale() {
        Locale locale = Locale.forLanguageTag(language());
        return locale.getLanguage().isEmpty() ? Locale.getDefault() : locale;
    }

    /** The name of the active language, as that language writes it. */
    public static String name() {
        return name(language());
    }

    /** The active locale in its own words, e.g. 日本語 (日本) or English (United States). */
    public static String displayName() {
        Locale locale = locale();
        return locale.getDisplayName(locale);
    }
}
