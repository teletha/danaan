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
import java.util.List;
import java.util.Map;

/** A pending form or question from OpenCode which waits for the user's answer. */
public record FormRequest(String id, String sessionID, String title, List<Field> fields) {

    /** One selectable answer option. */
    public record Option(String value, String label, String description) {

        @Override
        public String toString() {
            return label;
        }
    }

    /** One input of a form. */
    public record Field(String key, String title, String description, String type, String format, boolean required,
            boolean hidden, boolean custom, Object defaultValue, Double minimum, Double maximum, Integer minLength,
            Integer maxLength, Integer minItems, Integer maxItems, List<Option> options) {

        /** @return the visible field caption */
        public String caption() {
            return title == null || title.isBlank() ? key : title;
        }
    }

    public FormRequest {
        id = id == null ? "" : id;
        sessionID = sessionID == null ? "" : sessionID;
        title = title == null ? "" : title;
        fields = fields == null ? List.of() : List.copyOf(fields);
    }

    static FormRequest parse(Object json) {
        Map<String, Object> map = Json.map(json);
        String id = Json.string(map, "id");
        if (id == null || id.isBlank()) {
            return null;
        }
        List<Field> fields = new ArrayList<>();
        for (Object item : Json.list(map.get("fields"))) {
            Field field = parseField(item);
            if (field != null) {
                fields.add(field);
            }
        }
        return new FormRequest(id, Json.string(map, "sessionID"), Json.string(map, "title"), fields);
    }

    private static Field parseField(Object json) {
        Map<String, Object> map = Json.map(json);
        String key = Json.string(map, "key");
        if (key == null || key.isBlank()) {
            return null;
        }
        String type = Json.string(map, "type");
        type = type == null || type.isBlank() ? "string" : type;
        List<Option> options = new ArrayList<>();
        for (Object item : Json.list(map.get("options"))) {
            Map<String, Object> option = Json.map(item);
            String value = Json.string(option, "value");
            String label = Json.string(option, "label");
            if (value == null) {
                value = label;
            }
            if (value == null) {
                value = "";
            }
            if (label == null || label.isBlank()) {
                label = value;
            }
            options.add(new Option(value, label, Json.string(option, "description")));
        }
        return new Field(key, Json.string(map, "title"), Json.string(map, "description"), type,
                Json.string(map, "format"), Json.bool(map, "required"), Json.bool(map, "hidden"),
                Json.bool(map, "custom"), map.get("default"), doubleOrNull(Json.get(map, "minimum")),
                doubleOrNull(Json.get(map, "maximum")),
                integerOrNull(Json.get(map, "minLength")), integerOrNull(Json.get(map, "maxLength")),
                integerOrNull(Json.get(map, "minItems")), integerOrNull(Json.get(map, "maxItems")), List.copyOf(options));
    }

    private static Double doubleOrNull(Object value) {
        return value instanceof Number number ? number.doubleValue() : null;
    }

    private static Integer integerOrNull(Object value) {
        return value instanceof Number number ? number.intValue() : null;
    }
}
