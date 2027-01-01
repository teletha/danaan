/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.opencode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A small JSON reader and writer used for the OpenCode server protocol. The shared {@code kiss.JSON}
 * keeps arrays as numeric maps, which is awkward for arbitrary tool payloads, so the OpenCode client
 * keeps its own tree of maps, lists and primitives.
 */
final class Json {

    private final String text;

    private int index;

    private Json(String text) {
        this.text = text;
    }

    /** Parses a JSON document into maps, lists, strings, numbers, booleans and null. */
    static Object parse(String text) {
        if (text == null) {
            return null;
        }
        Json parser = new Json(text);
        parser.skipWhitespace();
        Object value = parser.value();
        parser.skipWhitespace();
        return value;
    }

    /** Serializes a value as compact JSON. */
    static String write(Object value) {
        StringBuilder out = new StringBuilder();
        write(out, value, -1);
        return out.toString();
    }

    /** Serializes a value as indented JSON for display in a tool card. */
    static String pretty(Object value) {
        StringBuilder out = new StringBuilder();
        write(out, value, 0);
        return out.toString();
    }

    /** Returns the named map value, or an empty map when the value is missing or not an object. */
    static Map<String, Object> map(Object value) {
        if (value instanceof Map<?, ?> map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> cast = (Map<String, Object>) map;
            return cast;
        }
        return Map.of();
    }

    /** Returns the named object field, or an empty map. */
    static Map<String, Object> map(Object value, String key) {
        return map(get(value, key));
    }

    /** Returns the value when it is a JSON array, otherwise an empty list. */
    static List<Object> list(Object value) {
        if (value instanceof List<?> list) {
            @SuppressWarnings("unchecked")
            List<Object> cast = (List<Object>) list;
            return cast;
        }
        return List.of();
    }

    /** Returns the named array field, or an empty list. */
    static List<Object> list(Object value, String key) {
        return list(get(value, key));
    }

    /** Returns the named field of an object. */
    static Object get(Object value, String key) {
        if (value instanceof Map<?, ?> map) {
            return map.get(key);
        }
        return null;
    }

    /** Returns the named string field, or null when it is missing. */
    static String string(Object value, String key) {
        Object field = get(value, key);
        return field == null ? null : field.toString();
    }

    /** Returns the named boolean field. */
    static boolean bool(Object value, String key) {
        Object field = get(value, key);
        return Boolean.TRUE.equals(field) || "true".equals(field);
    }

    /** Returns the named numeric field, or the fallback when it is missing or not numeric. */
    static long number(Object value, String key, long fallback) {
        Object field = get(value, key);
        if (field instanceof Number number) {
            return number.longValue();
        }
        if (field instanceof String text && !text.isBlank()) {
            try {
                return Long.parseLong(text);
            } catch (NumberFormatException e) {
                return fallback;
            }
        }
        return fallback;
    }

    /** Builds a linked map from alternating keys and values. */
    static Map<String, Object> object(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            if (pairs[i + 1] != null) {
                map.put(String.valueOf(pairs[i]), pairs[i + 1]);
            }
        }
        return map;
    }

    private static void write(StringBuilder out, Object value, int indent) {
        if (value == null) {
            out.append("null");
        } else if (value instanceof String string) {
            quote(out, string);
        } else if (value instanceof Boolean || value instanceof Number) {
            out.append(value);
        } else if (value instanceof Map<?, ?> map) {
            if (map.isEmpty()) {
                out.append("{}");
                return;
            }
            int child = indent < 0 ? -1 : indent + 1;
            out.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!first) {
                    out.append(',');
                }
                first = false;
                newline(out, child);
                quote(out, String.valueOf(entry.getKey()));
                out.append(indent < 0 ? ":" : ": ");
                write(out, entry.getValue(), child);
            }
            newline(out, child);
            out.append('}');
        } else if (value instanceof Iterable<?> iterable) {
            List<Object> items = new ArrayList<>();
            iterable.forEach(items::add);
            if (items.isEmpty()) {
                out.append("[]");
                return;
            }
            int child = indent < 0 ? -1 : indent + 1;
            out.append('[');
            for (int i = 0; i < items.size(); i++) {
                if (i > 0) {
                    out.append(',');
                }
                newline(out, child);
                write(out, items.get(i), child);
            }
            newline(out, child);
            out.append(']');
        } else {
            quote(out, value.toString());
        }
    }

    private static void newline(StringBuilder out, int indent) {
        if (indent < 0) {
            return;
        }
        out.append('\n').append("  ".repeat(Math.max(0, indent - 1)));
    }

    private static void quote(StringBuilder out, String text) {
        out.append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
            case '"' -> out.append("\\\"");
            case '\\' -> out.append("\\\\");
            case '\b' -> out.append("\\b");
            case '\f' -> out.append("\\f");
            case '\n' -> out.append("\\n");
            case '\r' -> out.append("\\r");
            case '\t' -> out.append("\\t");
            default -> {
                if (c < 0x20) {
                    out.append(String.format("\\u%04x", (int) c));
                } else {
                    out.append(c);
                }
            }
            }
        }
        out.append('"');
    }

    private Object value() {
        if (index >= text.length()) {
            throw new IllegalArgumentException("Unexpected end of JSON");
        }
        char c = text.charAt(index);
        return switch (c) {
        case '{' -> object();
        case '[' -> array();
        case '"' -> string();
        case 't' -> literal("true", Boolean.TRUE);
        case 'f' -> literal("false", Boolean.FALSE);
        case 'n' -> literal("null", null);
        default -> number();
        };
    }

    private Map<String, Object> object() {
        Map<String, Object> map = new LinkedHashMap<>();
        index++;
        skipWhitespace();
        if (peek('}')) {
            index++;
            return map;
        }
        while (true) {
            skipWhitespace();
            if (!peek('"')) {
                throw new IllegalArgumentException("Expected object key at " + index);
            }
            String key = string();
            skipWhitespace();
            if (!peek(':')) {
                throw new IllegalArgumentException("Expected ':' at " + index);
            }
            index++;
            skipWhitespace();
            map.put(key, value());
            skipWhitespace();
            if (peek(',')) {
                index++;
            } else if (peek('}')) {
                index++;
                return map;
            } else {
                throw new IllegalArgumentException("Expected ',' or '}' at " + index);
            }
        }
    }

    private List<Object> array() {
        List<Object> list = new ArrayList<>();
        index++;
        skipWhitespace();
        if (peek(']')) {
            index++;
            return list;
        }
        while (true) {
            skipWhitespace();
            list.add(value());
            skipWhitespace();
            if (peek(',')) {
                index++;
            } else if (peek(']')) {
                index++;
                return list;
            } else {
                throw new IllegalArgumentException("Expected ',' or ']' at " + index);
            }
        }
    }

    private String string() {
        index++;
        StringBuilder out = null;
        int start = index;
        while (index < text.length()) {
            char c = text.charAt(index);
            if (c == '"') {
                String value = out == null ? text.substring(start, index) : out.append(text, start, index).toString();
                index++;
                return value;
            }
            if (c == '\\') {
                if (out == null) {
                    out = new StringBuilder();
                }
                out.append(text, start, index);
                index++;
                if (index >= text.length()) {
                    throw new IllegalArgumentException("Unterminated escape");
                }
                char escape = text.charAt(index++);
                switch (escape) {
                case '"', '\\', '/' -> out.append(escape);
                case 'b' -> out.append('\b');
                case 'f' -> out.append('\f');
                case 'n' -> out.append('\n');
                case 'r' -> out.append('\r');
                case 't' -> out.append('\t');
                case 'u' -> {
                    if (index + 4 > text.length()) {
                        throw new IllegalArgumentException("Unterminated unicode escape");
                    }
                    out.append((char) Integer.parseInt(text.substring(index, index + 4), 16));
                    index += 4;
                }
                default -> throw new IllegalArgumentException("Unknown escape \\" + escape);
                }
                start = index;
            } else {
                index++;
            }
        }
        throw new IllegalArgumentException("Unterminated string");
    }

    private Object number() {
        int start = index;
        while (index < text.length()) {
            char c = text.charAt(index);
            if (c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E' || (c >= '0' && c <= '9')) {
                index++;
            } else {
                break;
            }
        }
        if (start == index) {
            throw new IllegalArgumentException("Unexpected character '" + text.charAt(index) + "' at " + index);
        }
        String number = text.substring(start, index);
        if (number.indexOf('.') >= 0 || number.indexOf('e') >= 0 || number.indexOf('E') >= 0) {
            return Double.parseDouble(number);
        }
        try {
            return Long.parseLong(number);
        } catch (NumberFormatException e) {
            return Double.parseDouble(number);
        }
    }

    private Object literal(String word, Object value) {
        if (text.startsWith(word, index)) {
            index += word.length();
            return value;
        }
        throw new IllegalArgumentException("Unexpected token at " + index);
    }

    private boolean peek(char expected) {
        return index < text.length() && text.charAt(index) == expected;
    }

    private void skipWhitespace() {
        while (index < text.length()) {
            char c = text.charAt(index);
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
                index++;
            } else {
                break;
            }
        }
    }
}
