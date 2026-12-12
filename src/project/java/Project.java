
/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
import static bee.api.License.*;

public class Project extends bee.api.Project {
    {
        product("io.github.teletha", "danaan", "1.0");
        describe("Danaan (Tuatha de Danaan) — a fast, local-first photo library for the desktop.");
        license(MIT);
        versionControlSystem("https://github.com/teletha/danaan");

        require("io.github.teletha", "sinobu");
        require("io.github.teletha", "psychopath");
        require("io.github.teletha", "imagify");
        require("io.github.teletha", "conjure");
        require("com.formdev", "flatlaf");
        require("com.formdev", "flatlaf-extras");
        require("com.formdev", "flatlaf-intellij-themes");
        require("com.miglayout", "miglayout-swing");
        require("org.xerial", "sqlite-jdbc");
        require("org.tukaani", "xz");
        require("org.jetbrains.pty4j", "pty4j");
        require("net.java.dev.jna", "jna");
        require("net.java.dev.jna", "jna-platform");
        require("org.slf4j", "slf4j-api");
        require("org.eclipse.jgit", "org.eclipse.jgit");
        require("io.github.teletha", "antibug").atTest();
    }
}
