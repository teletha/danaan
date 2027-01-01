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

/** One agent registered on the OpenCode server. */
public record AgentInfo(String id, String name, String description, String mode, boolean hidden, ModelRef model) {

    static AgentInfo parse(Object json) {
        Map<String, Object> map = Json.map(json);
        return new AgentInfo(Json.string(map, "id"), Json.string(map, "name"), Json.string(map, "description"),
                Json.string(map, "mode"), Json.bool(map, "hidden"), ModelRef.parse(map.get("model")));
    }

    /** Whether the agent can be selected on a session (primary agents only). */
    public boolean selectable() {
        return !hidden && (mode == null || !"subagent".equals(mode));
    }

    @Override
    public String toString() {
        return name == null || name.isBlank() ? id : name;
    }
}
