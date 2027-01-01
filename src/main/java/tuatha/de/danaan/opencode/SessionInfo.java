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

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Map;

/** One OpenCode session as listed by the server. */
public record SessionInfo(String id, String parentID, String title, Path directory, String agent, ModelRef model,
        long created, long updated, String outcome) {

    static SessionInfo parse(Object json) {
        Map<String, Object> map = Json.map(json);
        Map<String, Object> time = Json.map(map.get("time"));
        String directory = Json.string(Json.map(map.get("location")), "directory");
        Path path = null;
        if (directory != null && !directory.isBlank()) {
            try {
                path = Path.of(directory);
            } catch (InvalidPathException e) {
                // A directory from another platform cannot be used as a local path.
            }
        }
        ModelRef model = ModelRef.parse(map.get("model"));
        return new SessionInfo(String.valueOf(Json.string(map, "id")), Json.string(map, "parentID"),
                Json.string(map, "title"), path, Json.string(map, "agent"), model,
                Json.number(time, "created", 0), Json.number(time, "updated", 0), Json.string(map, "outcome"));
    }

    /** The title to display, with a readable fallback for untitled sessions. */
    public String displayTitle() {
        return title == null || title.isBlank() ? "無題のセッション" : title;
    }

    boolean isChild() {
        return parentID != null && !parentID.isBlank();
    }

    public SessionInfo withTitle(String title) {
        return new SessionInfo(id, parentID, title, directory, agent, model, created, updated, outcome);
    }

    public SessionInfo withAgent(String agent) {
        return new SessionInfo(id, parentID, title, directory, agent, model, created, updated, outcome);
    }

    public SessionInfo withModel(ModelRef model) {
        return new SessionInfo(id, parentID, title, directory, agent, model, created, updated, outcome);
    }

    /** Adds the directory requested at creation when the server response omits it. */
    public SessionInfo withDirectory(Path resolved) {
        return new SessionInfo(id, parentID, title, resolved, agent, model, created, updated, outcome);
    }
}
