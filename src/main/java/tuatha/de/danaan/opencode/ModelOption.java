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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One model entry from {@code GET /api/model}, including its capabilities and limits. */
public record ModelOption(String modelID, String providerID, String name, String type, List<String> variants,
        String status, boolean enabled, long contextLimit, long inputLimit, long outputLimit, Cost cost,
        List<String> inputModalities, List<String> outputModalities, boolean tools, boolean temperature,
        long released) {

    /** Token pricing reported by the OpenCode server. */
    public record Cost(double input, double output, double cacheRead, double cacheWrite) {
    }

    public ModelOption {
        variants = variants == null ? List.of() : List.copyOf(variants);
        inputModalities = inputModalities == null ? List.of() : List.copyOf(inputModalities);
        outputModalities = outputModalities == null ? List.of() : List.copyOf(outputModalities);
    }

    /** Compatibility constructor for a model reference without server metadata. */
    public ModelOption(String modelID, String providerID, String name, List<String> variants) {
        this(modelID, providerID, name, null, variants, null, true, 0, 0, 0, null, List.of(), List.of(), false, false, 0);
    }

    static ModelOption parse(Object json) {
        Map<String, Object> map = Json.map(json);
        String id = Json.string(map, "modelID");
        if (id == null || id.isBlank()) {
            id = Json.string(map, "id");
        }
        String provider = Json.string(map, "providerID");
        if (id == null || id.isBlank() || provider == null || provider.isBlank()) {
            return null;
        }
        Set<String> variants = new LinkedHashSet<>();
        for (Object item : Json.list(map.get("variants"))) {
            String variant = item instanceof Map<?, ?> ? Json.string(item, "id") : String.valueOf(item);
            if (variant != null && !variant.isBlank()) {
                variants.add(variant);
            }
        }
        Map<String, Object> limit = Json.map(map.get("limit"));
        long context = Json.number(limit, "context", 0);
        long input = Json.number(limit, "input", 0);
        long output = Json.number(limit, "output", 0);
        Map<String, Object> capabilities = Json.map(map.get("capabilities"));
        boolean tools = Json.bool(capabilities, "tools");
        boolean temperature = Json.bool(capabilities, "temperature");
        List<String> inputs = strings(Json.list(capabilities, "input"));
        List<String> outputs = strings(Json.list(capabilities, "output"));
        long released = Json.number(Json.map(map.get("time")), "released", 0);
        String status = Json.string(map, "status");
        boolean enabled = !map.containsKey("enabled") || Json.bool(map, "enabled");
        Cost cost = parseCost(map.get("cost"));
        return new ModelOption(id, provider, Json.string(map, "name"), Json.string(map, "type"), List.copyOf(variants),
                status, enabled, context, input, output, cost, inputs, outputs, tools, temperature, released);
    }

    private static Cost parseCost(Object raw) {
        Map<String, Object> map = null;
        if (raw instanceof List<?> list && !list.isEmpty()) {
            map = Json.map(list.get(0));
        } else if (raw instanceof Map<?, ?>) {
            map = Json.map(raw);
        }
        if (map == null || map.isEmpty()) {
            return null;
        }
        Map<String, Object> cache = Json.map(map.get("cache"));
        return new Cost(decimal(map, "input"), decimal(map, "output"), decimal(cache, "read"),
                decimal(cache, "write"));
    }

    private static double decimal(Map<String, Object> map, String key) {
        Object value = map.get(key);
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value instanceof String text && !text.isBlank()) {
            try {
                return Double.parseDouble(text);
            } catch (NumberFormatException e) {
                return 0;
            }
        }
        return 0;
    }

    private static List<String> strings(List<Object> items) {
        List<String> result = new ArrayList<>();
        for (Object item : items) {
            if (item != null && !item.toString().isBlank()) {
                result.add(item.toString());
            }
        }
        return List.copyOf(result);
    }

    /** Whether the server reports this model as currently usable. */
    public boolean usable() {
        return enabled && (status == null || !"deprecated".equalsIgnoreCase(status));
    }

    /** The provider and model in OpenCode's notation. */
    public String display() {
        return providerID + "/" + modelID;
    }

    /** The model name, falling back to its ID. */
    public String displayName() {
        return name == null || name.isBlank() ? modelID : name;
    }

    /** The label shown in the model selector. */
    public String label() {
        return displayName() + " — " + display();
    }

    /** Creates a model reference for the given variant; null keeps the model's default. */
    public ModelRef ref(String variant) {
        return new ModelRef(modelID, providerID, variant);
    }

    @Override
    public String toString() {
        return label();
    }
}
