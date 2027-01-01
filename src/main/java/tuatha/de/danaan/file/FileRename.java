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

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystemException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import kiss.I;
import tuatha.de.danaan.util.Translations;

/** Builds and applies a rename plan for items selected in one directory. */
public final class FileRename {

    private static final Pattern DEVICE_NAME = Pattern.compile("(?i)CON|PRN|AUX|NUL|CONIN\\$|CONOUT\\$|(?:COM|LPT)[1-9¹²³]");

    public enum Scope {
        FULL("Name and extension"), NAME("File name only"), EXTENSION("Extension only");

        private final String label;

        Scope(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public enum LetterCase {
        KEEP("Keep original case"), LOWER("Lowercase"), UPPER("Uppercase"), TITLE("Title case");

        private final String label;

        LetterCase(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        String format(String text) {
            return switch (this) {
            case KEEP -> text;
            case LOWER -> text.toLowerCase(Locale.ROOT);
            case UPPER -> text.toUpperCase(Locale.ROOT);
            case TITLE -> FileNameConversions.titleCase(text);
            };
        }
    }

    public enum Width {
        KEEP("Keep original width"), HALF("To half-width"), FULL("To full-width");

        private final String label;

        Width(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public enum Problem {
        INVALID_NAME("Invalid name"),
        DUPLICATE("Duplicate new name"),
        OCCUPIED("Name already in use"),
        MISSING("Source no longer exists"),
        UNAVAILABLE("Cannot access this item"),
        READ_ONLY("Read-only location"),
        ARCHIVE_FOLDER("Archive folders cannot be renamed"),
        INVALID_PATTERN("Invalid regular expression"),
        INVALID_REPLACEMENT("Invalid replacement expression");

        private final String label;

        Problem(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public record Item(Path path, boolean directory) {
        public String name() {
            return path.getFileName().toString();
        }

        public int stemLength() {
            return extensionStart(name(), directory);
        }
    }

    /** A non-null newName allows direct editing of a single item. */
    public record Rules(String newName, String search, String replacement, boolean regex, boolean matchCase,
            boolean allMatches, Scope scope, Width alphanumericWidth, Width kanaWidth, LetterCase letterCase,
            boolean number, int start, int digits) {
    }

    public record Change(Path source, Path target) {
    }

    public record Row(Item item, String name, boolean included, Problem problem) {
        public boolean changed() {
            return included && !item.name().equals(name);
        }

        Change change() {
            return new Change(item.path(), item.path().resolveSibling(name));
        }
    }

    public record Preview(List<Row> rows, Problem problem, String detail) {
        public List<Change> changes() {
            if (problem != null || rows.stream().anyMatch(row -> row.problem() != null)) {
                return List.of();
            }
            return rows.stream().filter(Row::changed).map(Row::change).toList();
        }
    }

    private FileRename() {
    }

    /** Calculates names and checks collisions without changing any files. Run off the EDT. */
    public static Preview preview(List<Item> items, Set<Path> excluded, Rules rules) {
        Pattern pattern;
        try {
            int flags = rules.matchCase() ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
            pattern = rules.search().isEmpty() ? null
                    : Pattern.compile(rules.regex() ? rules.search() : Pattern.quote(rules.search()), flags);
        } catch (PatternSyntaxException e) {
            return new Preview(originals(items, excluded), Problem.INVALID_PATTERN, e.getDescription());
        }
        String replacement = rules.regex() ? rules.replacement() : Matcher.quoteReplacement(rules.replacement());
        long nextNumber = rules.start();
        List<Row> rows = new ArrayList<>(items.size());
        List<Change> changes = new ArrayList<>();
        for (Item item : items) {
            checkCancelled();
            if (excluded.contains(item.path())) {
                rows.add(new Row(item, item.name(), false, null));
                continue;
            }
            String name;
            try {
                name = rename(item, rules, pattern, replacement, nextNumber++);
            } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
                return new Preview(originals(items, excluded), Problem.INVALID_REPLACEMENT, e.getMessage());
            }
            boolean changed = !name.equals(item.name());
            Problem problem = changed && !validName(item.path(), name) ? Problem.INVALID_NAME : null;
            Row row = new Row(item, name, true, problem);
            rows.add(row);
            if (changed && problem == null) {
                changes.add(row.change());
            }
        }
        Map<Path, Problem> problems = validate(changes);
        return new Preview(rows.stream().map(row -> problems.containsKey(row.item().path())
                ? new Row(row.item(), row.name(), row.included(), problems.get(row.item().path())) : row).toList(), null, null);
    }

    private static List<Row> originals(List<Item> items, Set<Path> excluded) {
        return items.stream().map(item -> new Row(item, item.name(), !excluded.contains(item.path()), null)).toList();
    }

    private static String rename(Item item, Rules rules, Pattern pattern, String replacement, long number) {
        String name = rules.newName() == null ? item.name() : rules.newName();
        int dot = extensionStart(name, item.directory());
        String stem = name.substring(0, dot);
        String extension = dot == name.length() ? "" : name.substring(dot + 1);
        name = switch (rules.scope()) {
        case FULL -> formatFullName(replace(name, rules, pattern, replacement), item.directory(), rules);
        case NAME -> format(replace(stem, rules, pattern, replacement), rules) + name.substring(dot);
        case EXTENSION -> item.directory() ? name : withExtension(stem, format(replace(extension, rules, pattern, replacement), rules));
        };
        if (rules.number() && !name.isBlank()) {
            dot = extensionStart(name, item.directory());
            String suffix = String.format(Locale.ROOT, "%0" + rules.digits() + "d", number);
            name = name.substring(0, dot) + "-" + suffix + name.substring(dot);
        }
        return name;
    }

    private static String withExtension(String stem, String extension) {
        return extension.isEmpty() ? stem : stem + "." + extension;
    }

    private static String replace(String name, Rules rules, Pattern pattern, String replacement) {
        if (pattern == null) {
            return name;
        }
        Matcher matcher = pattern.matcher(name);
        return rules.allMatches() ? matcher.replaceAll(replacement) : matcher.replaceFirst(replacement);
    }

    private static String formatFullName(String name, boolean directory, Rules rules) {
        int dot = extensionStart(name, directory);
        if (rules.alphanumericWidth() == Width.FULL && dot < name.length()) {
            // Keep the extension delimiter even when other ASCII punctuation is widened.
            return format(name.substring(0, dot), rules) + "." + format(name.substring(dot + 1), rules);
        }
        return format(name, rules);
    }

    private static String format(String name, Rules rules) {
        name = FileNameConversions.alphanumericWidth(name, rules.alphanumericWidth());
        name = FileNameConversions.kanaWidth(name, rules.kanaWidth());
        return rules.letterCase().format(name);
    }

    private static int extensionStart(String name, boolean directory) {
        int dot = name.lastIndexOf('.');
        return directory || dot <= 0 || dot == name.length() - 1 ? name.length() : dot;
    }

    private static boolean validName(Path source, String name) {
        if (name.isBlank() || name.equals(".") || name.equals("..")) {
            return false;
        }
        if (source.getFileSystem().getSeparator().equals("\\")) {
            int dot = name.indexOf('.');
            String first = (dot < 0 ? name : name.substring(0, dot)).stripTrailing();
            if (name.endsWith(" ") || name.endsWith(".") || name.length() > 255 || DEVICE_NAME.matcher(first).matches()) {
                return false;
            }
        }
        try {
            Path part = source.getFileSystem().getPath(name);
            return part.getRoot() == null && part.getNameCount() == 1 && part.toString().equals(name);
        } catch (InvalidPathException e) {
            return false;
        }
    }

    private static Map<Path, Problem> validate(List<Change> changes) {
        Set<Path> sources = new HashSet<>();
        Map<Path, Path> targets = new LinkedHashMap<>();
        Map<Path, Problem> problems = new LinkedHashMap<>();
        for (Change change : changes) {
            checkCancelled();
            Path source = change.source();
            Path target = change.target();
            Path other = targets.putIfAbsent(target, source);
            if (other != null) {
                problems.put(other, Problem.DUPLICATE);
                problems.put(source, Problem.DUPLICATE);
            }
            if (!sources.add(source)) {
                problems.put(source, Problem.DUPLICATE);
            }
        }
        for (Change change : changes) {
            checkCancelled();
            Path source = change.source();
            if (!problems.containsKey(source)) {
                Problem problem = checkChange(change, sources);
                if (problem != null) {
                    problems.put(source, problem);
                }
            }
        }
        return problems;
    }

    private static Problem checkChange(Change change, Set<Path> sources) {
        Path source = change.source();
        if (source.getFileSystem().isReadOnly()) {
            return Problem.READ_ONLY;
        }
        BasicFileAttributes attributes;
        try {
            attributes = Files.readAttributes(source, BasicFileAttributes.class, NOFOLLOW_LINKS);
        } catch (NoSuchFileException e) {
            return Problem.MISSING;
        } catch (IOException | RuntimeException e) {
            return Problem.UNAVAILABLE;
        }
        // Archive providers can move a directory entry while leaving or dropping its children.
        if (attributes.isDirectory() && source.getFileSystem() != FileSystems.getDefault()) {
            return Problem.ARCHIVE_FOLDER;
        }
        if (sources.contains(change.target())) {
            return null;
        }
        try {
            Files.readAttributes(change.target(), BasicFileAttributes.class, NOFOLLOW_LINKS);
            return caseChange(change) && isAlternateSpelling(change) ? null : Problem.OCCUPIED;
        } catch (NoSuchFileException e) {
            return null;
        } catch (IOException | RuntimeException e) {
            return Problem.UNAVAILABLE;
        }
    }

    private static boolean caseChange(Change change) {
        String original = change.source().getFileName().toString();
        String renamed = change.target().getFileName().toString();
        return !original.equals(renamed) && original.equalsIgnoreCase(renamed);
    }

    private static boolean isAlternateSpelling(Change change) throws IOException {
        if (!Files.isSameFile(change.source(), change.target())) {
            return false;
        }
        // A separate hard link with the requested spelling is still an occupied destination.
        String name = change.target().getFileName().toString();
        try (DirectoryStream<Path> siblings = Files.newDirectoryStream(change.source().getParent())) {
            for (Path sibling : siblings) {
                if (name.equals(sibling.getFileName().toString())) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void checkCancelled() {
        if (Thread.currentThread().isInterrupted()) {
            throw new CancellationException();
        }
    }

    /** Revalidates and stages the batch so names can be swapped and case-only changes work. */
    public static void apply(List<Change> changes) throws IOException {
        if (changes.isEmpty()) {
            return;
        }
        Path parent = changes.getFirst().source().getParent();
        for (Change change : changes) {
            Path target = change.target();
            if (parent == null || !parent.equals(change.source().getParent()) || !parent.equals(target.getParent())
                    || !validName(change.source(), target.getFileName().toString())) {
                throw new IllegalArgumentException("Each new name must be in the selected directory");
            }
        }
        var conflict = validate(changes).entrySet().stream().findFirst();
        if (conflict.isPresent()) {
            var issue = conflict.get();
            throw new FileSystemException(issue.getKey().toString(), null, Translations.text(issue.getValue().label()));
        }
        if (changes.size() == 1 && !caseChange(changes.getFirst())) {
            Change item = changes.getFirst();
            Files.move(item.source(), item.target());
            return;
        }

        List<Staged> staged = new ArrayList<>(changes.size());
        List<Staged> placed = new ArrayList<>(changes.size());
        try {
            for (Change change : changes) {
                Path temporary = parent.resolve(".danaan-rename-" + UUID.randomUUID());
                Files.move(change.source(), temporary);
                staged.add(new Staged(change, temporary));
            }
            for (Staged item : staged) {
                Files.move(item.temporary(), item.change().target());
                placed.add(item);
            }
        } catch (IOException | RuntimeException e) {
            throw rollback(staged, placed, e);
        }
    }

    private record Staged(Change change, Path temporary) {
    }

    private static IOException rollback(List<Staged> staged, List<Staged> placed, Exception failure) {
        Set<Staged> stranded = new HashSet<>();
        IOException report = new IOException(failure.getMessage(), failure);
        StringBuilder recovery = new StringBuilder();
        for (Staged item : placed.reversed()) {
            try {
                Files.move(item.change().target(), item.temporary());
            } catch (IOException | RuntimeException e) {
                stranded.add(item);
                recovery.append('\n').append(item.change().target()).append(" → ").append(item.change().source());
                report.addSuppressed(e);
            }
        }
        for (Staged item : staged.reversed()) {
            if (!stranded.contains(item)) {
                try {
                    Files.move(item.temporary(), item.change().source());
                } catch (IOException | RuntimeException e) {
                    recovery.append('\n').append(item.temporary()).append(" → ").append(item.change().source());
                    report.addSuppressed(e);
                }
            }
        }
        if (recovery.isEmpty()) {
            return report;
        }
        return new IOException(Translations.text("Some original names could not be restored. Current path → original path:")
                + recovery, report);
    }
}
