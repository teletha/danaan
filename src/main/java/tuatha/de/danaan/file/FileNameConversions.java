/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.file;

import java.text.Normalizer;
import java.text.Normalizer.Form;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import tuatha.de.danaan.file.FileRename.Width;

/** Width and case conversion restricted to the characters the user chose to change. */
final class FileNameConversions {

    private static final int FULL_WIDTH_OFFSET = 0xFEE0;

    private static final String NARROW_SYMBOLS = " ¢£¬¯¦¥₩⦅⦆";

    private static final String WIDE_SYMBOLS = "　￠￡￢￣￤￥￦｟｠";

    private static final Pattern HALF_WIDTH_KANA = Pattern.compile("[\\uFF61-\\uFF9F]+");

    private static final String WORD_CHARACTERS = "[\\p{L}\\p{M}\\p{N}]+";

    private static final Pattern WORD = Pattern.compile(WORD_CHARACTERS + "(?:['’＇]" + WORD_CHARACTERS + ")*");

    private static final Map<Character, String> NARROW_KANA = narrowKanaCharacters();

    private FileNameConversions() {
    }

    static String alphanumericWidth(String text, Width width) {
        if (width == Width.KEEP) {
            return text;
        }
        boolean widen = width == Width.FULL;
        String from = widen ? NARROW_SYMBOLS : WIDE_SYMBOLS;
        String to = widen ? WIDE_SYMBOLS : NARROW_SYMBOLS;
        StringBuilder converted = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (widen && '!' <= ch && ch <= '~') {
                converted.append((char) (ch + FULL_WIDTH_OFFSET));
            } else if (!widen && '！' <= ch && ch <= '～') {
                converted.append((char) (ch - FULL_WIDTH_OFFSET));
            } else {
                int symbol = from.indexOf(ch);
                converted.append(symbol < 0 ? ch : to.charAt(symbol));
            }
        }
        return converted.toString();
    }

    static String kanaWidth(String text, Width width) {
        return switch (width) {
        case KEEP -> text;
        case FULL -> HALF_WIDTH_KANA.matcher(text).replaceAll(match -> Matcher.quoteReplacement(
                Normalizer.normalize(match.group(), Form.NFKC).replace('\u3099', '゛').replace('\u309A', '゜')));
        case HALF -> narrowKana(text);
        };
    }

    private static String narrowKana(String text) {
        StringBuilder converted = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            String replacement = NARROW_KANA.get(ch);
            if (replacement == null) {
                converted.append(ch);
            } else {
                converted.append(replacement);
            }
        }
        return converted.toString();
    }

    private static Map<Character, String> narrowKanaCharacters() {
        Map<Character, String> characters = new HashMap<>();
        for (char kana = '｡'; kana <= 'ﾟ'; kana++) {
            String half = String.valueOf(kana);
            String full = Normalizer.normalize(half, Form.NFKC);
            characters.put(full.charAt(0), half);
            for (char mark = 'ﾞ'; mark <= 'ﾟ'; mark++) {
                String combined = Normalizer.normalize(half + mark, Form.NFKC);
                if (combined.length() == 1) {
                    characters.put(combined.charAt(0), half + mark);
                }
            }
        }
        characters.put('゛', "ﾞ");
        characters.put('゜', "ﾟ");
        return Map.copyOf(characters);
    }

    static String titleCase(String text) {
        return WORD.matcher(text).replaceAll(match -> Matcher.quoteReplacement(titleWord(match.group())));
    }

    private static String titleWord(String text) {
        String word = text.toLowerCase(Locale.ROOT);
        for (int offset = 0; offset < word.length();) {
            int codePoint = word.codePointAt(offset);
            int after = offset + Character.charCount(codePoint);
            if (Character.isLowerCase(codePoint)) {
                int title = Character.toTitleCase(codePoint);
                String initial = Character.toString(title);
                if (title == codePoint) {
                    String upper = initial.toUpperCase(Locale.ROOT);
                    int firstEnd = Character.charCount(upper.codePointAt(0));
                    initial = upper.substring(0, firstEnd) + upper.substring(firstEnd).toLowerCase(Locale.ROOT);
                }
                return word.substring(0, offset) + initial + word.substring(after);
            }
            offset = after;
        }
        return word;
    }
}
