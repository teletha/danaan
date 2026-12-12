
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
        describe("""
                **Danaan (Tuatha de Danaan)** is a desktop *god application*: a fast, local-first suite that gathers the tools a power user would otherwise install one by one. It is written in Java so the same layout, shortcuts, themes, and behavior carry across platforms, and every activity shares one window, one action registry, and one visual language. The name comes from the submarine [*Tuatha de Danaan*](https://dic.pixiv.net/a/%E3%83%88%E3%82%A5%E3%82%A2%E3%83%8F%E3%83%BC%E3%83%BB%E3%83%87%E3%83%BB%E3%83%80%E3%83%8A%E3%83%B3) in the light novel *Full Metal Panic!*

                - **Launcher** — summon a keyboard-driven palette over any application with a global hotkey. It indexes installed programs, remembers what you launch, jumps to favorite folders by number, runs built-in commands (file manager, media library, console, display-mode toggle), and searches the web without leaving the keyboard.
                - **File manager** — browse with pinned folder tabs instead of a directory tree, with clipboard and drag-and-drop, rename, batch delete backed by native Windows handling, ZIP compression, archive extraction, "open with" and run-as-administrator, hidden-file and size-unit preferences, and a terminal opened at the current folder.
                - **Media library** — watch any number of folders and keep a SQLite catalog in sync incrementally, with live file-system events and a repair sweep. It reads EXIF, generates and caches thumbnails, derives smart tags from folder names, imports Picasa album keywords, and tracks tags, favorites, ratings, captions, near-duplicates, and perceptual similarity; images inside ZIP/7z archives are indexed in place.
                - **Media viewer** — present images and video full screen with a video-site-style overlay, slideshow, zoom, libmpv playback (subtitles, chapters, speed, volume, resume), and a shortcut sheet generated from the live action registry. Navigation, selection, and playback stay on the keyboard.
                - **Music player** — local audio rides the same libmpv core and viewer shell, so transport, volume, speed, and resume behave exactly as they do for video.
                - **Git manager** — treat a workspace folder of repositories as one dashboard: status, ahead/behind counts, modified and untracked files, commit/push/pull, credentials, and a sync log. Background passes pull automatically, manual passes commit and push, and conflicts are resolved one file at a time.
                - **Terminal multiplexer** — run multiple shell sessions in a vertical tab strip, rendered by libghostty-vt over pty4j with themes, backgrounds, fonts, selection, unread markers, and notifications. Console tabs remember the OpenCode session open in their directory, so a coding conversation can be restored with the tab.
                - **Utility toy box** — a growing set of small tools: searchable settings with one-file backup and import, theme and app-icon pickers, display-mode switching, a tag manager, archive browsing, an action/shortcut editor, a UI inspector, a live component showcase, and an update checker.

                Everything is built on a reusable Swing component kit (laevatain), a shared action registry with rebindable shortcuts, FlatLaf themes with dark mode and live font scaling, English/Japanese localization, and a task system with progress, cancellation, and notifications. Danaan runs on Java 25, keeps its catalog in a local SQLite file, and needs no cloud account.
                """);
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
