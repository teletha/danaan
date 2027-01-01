/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.opencode.ui;

import java.awt.Color;
import java.util.Locale;

import laevatain.preference.Theme;

/** Stable, theme-aware colours used to identify each OpenCode agent. */
final class AgentColors {

    private static final Color[] FALLBACK = { new Color(0x2859CB), new Color(0x7A42C8), new Color(0xC25A1E),
            new Color(0x1D7A5A), new Color(0x0E7490), new Color(0xB02E5A), new Color(0xA16207),
            new Color(0x4F46E5) };

    private AgentColors() {
    }

    /** The base hue for an agent ID; known agents keep a fixed colour and others hash stably. */
    static Color base(String agentId) {
        String id = agentId == null ? "" : agentId.trim().toLowerCase(Locale.ROOT);
        return switch (id) {
        case "build" -> new Color(0x2859CB);
        case "plan" -> new Color(0x7A42C8);
        case "orchestrator" -> new Color(0xC25A1E);
        case "general" -> new Color(0x1D7A5A);
        case "explore" -> new Color(0x0E7490);
        case "review" -> new Color(0xB02E5A);
        default -> FALLBACK[Math.floorMod(id.hashCode(), FALLBACK.length)];
        };
    }

    /** Readable agent colour for text on the current theme. */
    static Color foreground(String agentId) {
        Color base = base(agentId);
        return Theme.isDark() ? Theme.mix(base, Color.WHITE, 0.42) : Theme.mix(base, Color.BLACK, 0.12);
    }

    /** Soft tinted background for the agent chip. */
    static Color background(String agentId) {
        return Theme.mix(Theme.SURFACE, base(agentId), Theme.isDark() ? 0.24 : 0.13);
    }

    /** Hover background for the agent chip. */
    static Color hover(String agentId) {
        return Theme.mix(Theme.SURFACE, base(agentId), Theme.isDark() ? 0.34 : 0.22);
    }

    /** Muted border for the agent chip. */
    static Color border(String agentId) {
        return Theme.mix(background(agentId), base(agentId), 0.45);
    }
}
