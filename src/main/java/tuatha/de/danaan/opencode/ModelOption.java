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

/** One model entry from {@code GET /api/model}. */
public record ModelOption(String modelID, String providerID, String name, List<String> variants) {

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
        return new ModelOption(id, provider, Json.string(map, "name"), List.copyOf(variants));
    }

    /** The provider and model in OpenCode's notation. */
    public String display() {
        return providerID + "/" + modelID;
    }

    /** The label shown in the model selector. */
    public String label() {
        String label = name == null || name.isBlank() ? modelID : name;
        return label + " — " + display();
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
