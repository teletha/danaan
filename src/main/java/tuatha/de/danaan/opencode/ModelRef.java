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

import java.util.Map;

/** Identifies one model variant selected for a session. */
public record ModelRef(String id, String providerID, String variant) {

    static ModelRef parse(Object json) {
        Map<String, Object> map = Json.map(json);
        String id = Json.string(map, "id");
        String provider = Json.string(map, "providerID");
        if (id == null || id.isBlank() || provider == null || provider.isBlank()) {
            return null;
        }
        return new ModelRef(id, provider, Json.string(map, "variant"));
    }

    /** The provider and model in OpenCode's own {@code provider/model} notation. */
    public String display() {
        return providerID + "/" + id;
    }

    /** A short label which omits the default variant. */
    public String label() {
        String variant = normalizedVariant();
        return variant == null ? display() : display() + " (" + variant + ")";
    }

    /** The variant only when it is not the default placeholder. */
    public String normalizedVariant() {
        if (variant == null || variant.isBlank() || "default".equalsIgnoreCase(variant)) {
            return null;
        }
        return variant;
    }

    @Override
    public String toString() {
        return label();
    }
}
