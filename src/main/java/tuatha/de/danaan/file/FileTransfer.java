/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.file;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Plans a copy or move to one destination folder: which destination name each source gets and how
 * name collisions are resolved. Pure and filesystem-based, so the transfer dialog can re-plan
 * live while the user picks a destination, renames entries, or changes the conflict policy.
 */
public final class FileTransfer {

    /** Whether the originals stay in place after the transfer. */
    public enum Mode {
        COPY, MOVE
    }

    /** How a destination name that is already taken is resolved. */
    public enum Conflict {
        REPLACE("上書き"), SKIP("無視"), RENAME("名前変更");

        private final String label;

        Conflict(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** The outcome planned for one source item. */
    public enum Status {
        OK("OK"), REPLACE("上書き"), MERGE("統合"), SKIP("無視"), RENAME("名前変更"), ERROR("要確認");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** Why an item cannot be transferred as planned. */
    public enum Problem {
        INVALID_DESTINATION("宛先フォルダがありません。"),
        INVALID_NAME("この名前は使用できません。"),
        DUPLICATE_NAME("同じ宛先名が重複しています。"),
        SAME_FOLDER("移動先が現在のフォルダです。"),
        INTO_SUBTREE("元のフォルダの配下には指定できません。"),
        MISSING_SOURCE("転送元が存在しません。");

        private final String label;

        Problem(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** One selected item about to be transferred. */
    public record Item(Path source, String name, boolean directory, long size, long modified) {
    }

    /** The planned destination of one item, with the collision resolution that applies to it. */
    public record Row(Item item, String destinationName, Path destination, Conflict conflict, Status status,
            Problem problem) {

        /** Whether executing this row would write anything. */
        public boolean executable() {
            return status == Status.OK || status == Status.REPLACE || status == Status.MERGE || status == Status.RENAME;
        }
    }

    /**
     * An executable transfer: the sources to write, their explicit destinations, and whether the
     * whole-folder psychopath operation (the fast path) reproduces exactly this plan.
     */
    public record Plan(Mode mode, Path destination, List<Path> sources, List<Path> destinations, boolean replace,
            boolean fastPath, boolean openDestination) {
    }

    private FileTransfer() {
    }

    /**
     * Computes the destination name and status of every item for {@code destination}, which must
     * be an absolute directory. {@code defaultConflict} applies to every collision without an
     * entry in {@code overrides}; {@code customNames} holds names the user typed over a suggestion.
     */
    public static List<Row> plan(Mode mode, List<Item> items, Path destination, Conflict defaultConflict,
            Map<Path, Conflict> overrides, Map<Path, String> customNames) {
        List<Row> rows = new ArrayList<>();
        Set<Path> reserved = new HashSet<>();
        // A missing destination is fine: the transfer creates it. An existing file is not.
        boolean destinationValid = destination != null
                && (!Files.exists(destination) || Files.isDirectory(destination));
        for (Item item : items) {
            Path source = item.source().toAbsolutePath().normalize();
            String custom = customNames.get(item.source());
            String wanted = custom != null ? custom : item.name();
            Path target = destination == null ? null : destination.resolve(wanted);
            if (!destinationValid) {
                rows.add(new Row(item, wanted, target, null, Status.ERROR, Problem.INVALID_DESTINATION));
                continue;
            }
            if (!Files.exists(source)) {
                rows.add(new Row(item, wanted, target, null, Status.ERROR, Problem.MISSING_SOURCE));
                continue;
            }
            if (item.directory() && destination.startsWith(source)) {
                rows.add(new Row(item, wanted, target, null, Status.ERROR, Problem.INTO_SUBTREE));
                continue;
            }
            if (mode == Mode.MOVE && destination.equals(source.getParent())) {
                rows.add(new Row(item, wanted, target, null, Status.ERROR, Problem.SAME_FOLDER));
                continue;
            }
            if (nameProblem(wanted) != null) {
                rows.add(new Row(item, wanted, target, null, Status.ERROR, Problem.INVALID_NAME));
                continue;
            }
            boolean onDisk = Files.exists(target);
            boolean reservedByPlan = reserved.contains(target);
            if (!onDisk && !reservedByPlan) {
                rows.add(new Row(item, wanted, target, null, custom != null ? Status.RENAME : Status.OK, null));
                reserved.add(target);
                continue;
            }
            Conflict resolution = overrides.getOrDefault(item.source(), defaultConflict);
            if (reservedByPlan && resolution != Conflict.RENAME) {
                // Two planned rows cannot write the same destination; only auto-renaming is safe.
                rows.add(new Row(item, wanted, target, resolution, Status.ERROR, Problem.DUPLICATE_NAME));
                continue;
            }
            switch (resolution) {
            case REPLACE -> {
                rows.add(new Row(item, wanted, target, resolution, Status.REPLACE, null));
                reserved.add(target);
            }
            case SKIP -> {
                if (item.directory() && Files.isDirectory(target)) {
                    // Agreeing on a folder's name does not mean its contents already agree with it:
                    // merge the trees and leave only files which actually collide at the destination.
                    rows.add(new Row(item, wanted, target, resolution, Status.MERGE, null));
                    reserved.add(target);
                } else {
                    rows.add(new Row(item, wanted, target, resolution, Status.SKIP, null));
                }
            }
            case RENAME -> {
                String unique = uniqueName(mode, wanted, item.directory(), destination, reserved);
                Path renamed = destination.resolve(unique);
                rows.add(new Row(item, unique, renamed, resolution, Status.RENAME, null));
                reserved.add(renamed);
            }
            }
        }
        return List.copyOf(rows);
    }

    /**
     * Builds the executable plan from the dialog's rows, dropping excluded, skipped, and erroneous
     * items. The fast path (whole-folder copy/move) applies only when every row runs under its
     * original name and all collisions share one resolution, which is exactly what the
     * psychopath {@code replace} flag expresses.
     */
    public static Plan toPlan(Mode mode, Path destination, List<Row> rows, Set<Path> excluded,
            boolean openDestination) {
        List<Row> executed = rows.stream()
                .filter(row -> !excluded.contains(row.item().source()) && row.executable())
                .toList();
        Set<Conflict> resolutions = new HashSet<>();
        boolean fastPath = excluded.isEmpty() && executed.size() == rows.size();
        for (Row row : rows) {
            if (row.status() == Status.RENAME || row.status() == Status.SKIP || row.status() == Status.ERROR) {
                fastPath = false;
            }
            if (row.conflict() != null) {
                resolutions.add(row.conflict());
            }
        }
        fastPath = fastPath && resolutions.size() <= 1;
        boolean replace = rows.stream().anyMatch(row -> row.status() == Status.REPLACE);
        List<Path> sources = executed.stream().map(row -> row.item().source()).toList();
        List<Path> destinations = executed.stream().map(Row::destination).toList();
        return new Plan(mode, destination, sources, destinations, replace, fastPath, openDestination);
    }

    /** Finds the first free variant of {@code name} in {@code destination}, avoiding planned rows. */
    static String uniqueName(Mode mode, String name, boolean directory, Path destination, Set<Path> reserved) {
        String stem = name;
        String extension = "";
        if (!directory) {
            int dot = name.lastIndexOf('.');
            if (dot > 0 && dot < name.length() - 1) {
                stem = name.substring(0, dot);
                extension = name.substring(dot);
            }
        }
        for (int suffix = 1;; suffix++) {
            String candidate;
            if (mode == Mode.COPY) {
                candidate = suffix == 1 ? stem + " - コピー" + extension
                        : stem + " - コピー (" + suffix + ")" + extension;
            } else {
                candidate = stem + " (" + (suffix + 1) + ")" + extension;
            }
            Path target = destination.resolve(candidate);
            if (!Files.exists(target) && !reserved.contains(target)) {
                return candidate;
            }
        }
    }

    /** Returns the problem preventing {@code name} from being one path segment, or null if usable. */
    static Problem nameProblem(String name) {
        if (name == null || name.isBlank() || name.equals(".") || name.equals("..") || name.endsWith(".")
                || name.endsWith(" ")
                || name.matches(".*[\\\\/:*?\"<>|\\p{Cntrl}].*")) {
            return Problem.INVALID_NAME;
        }
        String stem = name.split("\\.", 2)[0].toUpperCase(Locale.ROOT);
        if (stem.matches("CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9]")) {
            return Problem.INVALID_NAME;
        }
        return null;
    }
}
