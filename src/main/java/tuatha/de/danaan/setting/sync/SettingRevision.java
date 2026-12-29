/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.setting.sync;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/** Immutable changes. More than one head means that devices edited without seeing each other. */
record SettingRevision(String id, String key, String value, Set<String> parents) {

    static SettingRevision create(String key, String value, Set<String> parents) {
        return new SettingRevision(UUID.randomUUID().toString(), key, value, Set.copyOf(parents));
    }

    String encode() throws IOException {
        Properties fields = new Properties();
        fields.setProperty("id", id);
        fields.setProperty("key", key);
        fields.setProperty("value", value);
        fields.setProperty("parents", String.join(",", new TreeSet<>(parents)));
        StringWriter text = new StringWriter();
        fields.store(text, null);
        return text.toString();
    }

    static SettingRevision decode(String text) throws IOException {
        Properties fields = new Properties();
        try {
            fields.load(new StringReader(text));
            String id = fields.getProperty("id");
            String key = fields.getProperty("key");
            String value = fields.getProperty("value");
            Set<String> parents = ids(fields.getProperty("parents", ""));
            if (id == null || !UUID.fromString(id).toString().equals(id) || key == null || key.isBlank()
                    || value == null || parents.contains(id)) {
                throw new IllegalArgumentException();
            }
            for (String parent : parents) {
                if (!UUID.fromString(parent).toString().equals(parent)) {
                    throw new IllegalArgumentException();
                }
            }
            return new SettingRevision(id, key, value, parents);
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid setting revision.", e);
        }
    }

    static Set<String> ids(String csv) {
        return csv.isEmpty() ? Set.of() : Set.of(csv.split(",", -1));
    }

    /** Returns null for incomplete histories, for example an upload whose parents aren't listed yet. */
    static List<SettingRevision> heads(String key, Collection<SettingRevision> revisions, Set<String> known) {
        Map<String, SettingRevision> all = new HashMap<>();
        Set<String> referenced = new TreeSet<>();
        for (SettingRevision revision : revisions) {
            if (revision.key.equals(key)) {
                all.put(revision.id, revision);
                referenced.addAll(revision.parents);
            }
        }
        if (!all.keySet().containsAll(known) || !all.keySet().containsAll(referenced)) {
            return null;
        }
        List<SettingRevision> heads = new ArrayList<>();
        for (String id : new TreeSet<>(all.keySet())) {
            if (!referenced.contains(id)) {
                heads.add(all.get(id));
            }
        }
        return !all.isEmpty() && heads.isEmpty() ? null : heads;
    }
}
