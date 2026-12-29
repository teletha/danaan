/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.terminal;

import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

import tuatha.de.danaan.setting.NushellSettings;
import tuatha.de.danaan.setting.NushellSettings.Color;

/** Identifies Nushell's three styled roles so an open console can recolor them without sending input. */
final class NushellColors {

    private static final String STYLES = """
            let prompt_color = (ansi --escape {fg: '%s'})
            let prompt = ($env.PROMPT_COMMAND? | default {|| pwd })
            let indicator = ($env.PROMPT_INDICATOR? | default '> ')
            $env.PROMPT_COMMAND = {||
                let text = if ($prompt | describe) == 'closure' { do $prompt } else { $prompt }
                $'($prompt_color)($text | ansi strip)(ansi reset)'
            }
            $env.PROMPT_INDICATOR = {||
                let text = if ($indicator | describe) == 'closure' { do $indicator } else { $indicator }
                $'($prompt_color)($text | ansi strip)(ansi reset)'
            }
            let config = ($env.config? | default {})
            let colors = ($config.color_config? | default {})
            let standard_shapes = [
                and binary block bool cellpath closure custom datetime directory
                external external_resolved externalarg filepath flag float garbage
                glob_interpolation globpattern int internalcall keyword list literal
                match_pattern nothing operator or pipe range raw_string record redirection
                signature string string_interpolation table variable vardecl
            ] | each {|name| $'shape_($name)' }
            let custom_shapes = ($colors | columns | where {|name| $name | str starts-with 'shape_' })
            let input = {fg: '%s'}
            let themed = ($standard_shapes | append $custom_shapes | uniq
                | reduce --fold $colors {|name, result| $result | upsert $name $input }
                | merge {shape_matching_brackets: {fg: $input.fg, attr: u}, header: {fg: '%s', attr: b}})
            $env.config = ($config | merge {color_config: $themed})
            """;

    private final NushellSettings settings;

    // Use per-session truecolors as markers rather than replacing ANSI palette entries that other programs use.
    private final int marker = ThreadLocalRandom.current().nextInt(0x1000000 - 3);

    NushellColors(NushellSettings settings) {
        this.settings = settings;
    }

    String[] command(Path shell) {
        String command = STYLES.formatted(marker(0), marker(1), marker(2));
        return new String[] {shell.toString(), "--execute", command};
    }

    Styles styles(TerminalPalette theme) {
        return new Styles(marker, rgb(theme, settings.displayedColor(settings.promptColor)),
                rgb(theme, settings.displayedColor(settings.inputColor)),
                rgb(theme, settings.displayedColor(settings.tableHeaderColor)), settings.promptBold.get());
    }

    private String marker(int role) {
        return String.format(Locale.ROOT, "#%06X", marker + role);
    }

    private static int rgb(TerminalPalette theme, String value) {
        Color preset = Color.preset(value);
        return preset == null ? Integer.parseInt(value.substring(1), 16) : theme.rgb(preset.paletteIndex());
    }

    record Styles(int marker, int prompt, int input, int header, boolean promptBold) {
        int color(int rgb) {
            return switch (rgb - marker) {
            case 0 -> prompt;
            case 1 -> input;
            case 2 -> header;
            default -> rgb;
            };
        }

        boolean isPrompt(int rgb) {
            return rgb == marker;
        }
    }
}
