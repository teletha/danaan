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

/** A permission request waiting for the user's decision. */
public record PermissionRequest(String id, String sessionID, String action, List<String> resources, String message) {

    static PermissionRequest parse(Object json) {
        Map<String, Object> map = Json.map(json);
        String id = Json.string(map, "id");
        if (id == null || id.isBlank()) {
            return null;
        }
        List<String> resources = new ArrayList<>();
        for (Object item : Json.list(map.get("resources"))) {
            if (item != null) {
                resources.add(String.valueOf(item));
            }
        }
        return new PermissionRequest(id, Json.string(map, "sessionID"), Json.string(map, "action"),
                List.copyOf(resources), Json.string(map, "message"));
    }
}
