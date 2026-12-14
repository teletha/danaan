/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.media;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import imagify.Imagify;
import tuatha.de.danaan.media.store.Archives;
import tuatha.de.danaan.setting.AiEditSettings;

/**
 * Applies one text instruction to a photo through OpenCode, keeping the original untouched.
 * <p>
 * The photo is copied into a scratch directory and the agent only ever sees that copy: it reads
 * {@code input.*} and writes {@code output.png}. When it finishes, the result is verified, saved
 * next to the original with an {@code _edited} suffix, and the instruction is written beside it as
 * a small text file, so the edit stays reproducible without touching the source.
 * </p>
 */
public final class AiImageEditor {

    /** Receives one line of the OpenCode output as it arrives. */
    @FunctionalInterface
    public interface Output {
        void line(String text);
    }

    /** The name the agent reads. */
    private static final String INPUT = "input";

    /** The name the agent writes. */
    private static final String OUTPUT = "output.png";

    /** The file carrying the detailed instructions. */
    private static final String PROMPT = "prompt.txt";

    /**
     * The short message handed to the agent. The instructions themselves travel in
     * {@link #PROMPT}: a Windows batch shim runs through cmd, which mangles quotes, percent signs
     * and line breaks inside arguments.
     */
    private static final String MESSAGE = "Read " + PROMPT + " in the current directory and carry out the instructions in it.";

    private AiImageEditor() {
    }

    /**
     * Runs one AI edit and saves the result beside the original.
     *
     * @param photo the source photo, never modified
     * @param instruction the edit in natural language
     * @param model the model to run, or null to use the configured default
     * @param output receives the agent's output lines, may be null
     * @return the saved image
     * @throws IOException when the source cannot be read, the run fails or no image comes back
     */
    public static Path edit(Photo photo, String instruction, String model, Output output) throws IOException {
        AiEditSettings settings = AiEditSettings.get();
        String chosen = model == null || model.isBlank() ? settings.model.get() : model;
        Path workspace = Files.createTempDirectory("danaan-ai-edit");
        try {
            String input = INPUT + extension(photo);
            Files.write(workspace.resolve(input), read(photo));
            Files.writeString(workspace.resolve(PROMPT), prompt(input, OUTPUT, instruction), StandardCharsets.UTF_8);
            ProcessBuilder builder = new ProcessBuilder(command(settings.command.get(), chosen, MESSAGE));
            builder.directory(workspace.toFile());
            builder.redirectErrorStream(true);
            Process process = builder.start();
            // OpenCode accepts piped input on stdin, so an open pipe would keep it waiting
            // forever; there is nothing to send.
            process.getOutputStream().close();
            Thread pump = new Thread(() -> pump(process.getInputStream(), output), "danaan-ai-edit-log");
            pump.setDaemon(true);
            pump.start();
            if (!await(process, settings.timeoutMinutes.get())) {
                stop(process);
                throw new IOException("AI編集がタイムアウトしました");
            }
            int code = process.exitValue();
            Path result = workspace.resolve(OUTPUT);
            if (!Files.isRegularFile(result)) {
                throw new IOException("AI編集の出力が見つかりませんでした (終了コード " + code + ")");
            }
            byte[] encoded = Files.readAllBytes(result);
            try {
                Imagify.read(encoded).toBufferedImage();
            } catch (RuntimeException | LinkageError e) {
                throw new IOException("AI編集の出力を画像として読み込めませんでした", e);
            }
            Path target = nextTarget(folder(photo), baseName(photo.fileName()), "png");
            Files.copy(result, target);
            writeInstruction(target, instruction, chosen);
            return target;
        } finally {
            delete(workspace);
        }
    }

    /**
     * Lists the models OpenCode can run, for the picker in the edit dialog.
     *
     * @return one {@code provider/model} per line, or an empty list when OpenCode is missing
     */
    public static List<String> models() {
        List<String> command = new ArrayList<>(executable(AiEditSettings.get().command.get()));
        command.add("models");
        List<String> models = new ArrayList<>();
        try {
            Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(),
                    StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    if (!line.isEmpty()) {
                        models.add(line);
                    }
                }
            }
            process.waitFor(30, TimeUnit.SECONDS);
        } catch (IOException e) {
            // The picker simply falls back to the default model.
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return models;
    }

    /** Reads the original bytes, from the archive for virtual entries. */
    private static byte[] read(Photo photo) throws IOException {
        return photo.archived() ? Archives.read(photo) : Files.readAllBytes(photo.path());
    }

    /** The folder the edited copy is saved into. */
    static Path folder(Photo photo) {
        Path base = photo.archived() ? photo.origin() : photo.path();
        Path folder = base == null ? null : base.getParent();
        return folder == null ? Path.of(System.getProperty("user.home")) : folder;
    }

    /** The file name without its extension. */
    static String baseName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return "photo";
        }
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    /** The next free {@code base_edited} name, numbered after the first one. */
    static Path nextTarget(Path folder, String base, String extension) {
        Path candidate = folder.resolve(base + "_edited." + extension);
        int index = 2;
        while (Files.exists(candidate) || Files.exists(instructionFile(candidate))) {
            candidate = folder.resolve(base + "_edited_" + index + "." + extension);
            index++;
        }
        return candidate;
    }

    /** The text file which records the instruction for one edited image. */
    static Path instructionFile(Path image) {
        String name = image.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return image.resolveSibling((dot > 0 ? name.substring(0, dot) : name) + ".txt");
    }

    /** Writes the instruction beside the image so the edit can be traced later. */
    private static void writeInstruction(Path image, String instruction, String model) throws IOException {
        String text = """
                AI edit
                date: %s
                model: %s
                instruction:
                %s
                """.formatted(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").format(LocalDateTime.now()),
                model == null || model.isBlank() ? "(default)" : model, instruction == null ? "" : instruction.trim());
        Files.writeString(instructionFile(image), text, StandardCharsets.UTF_8);
    }

    /** The prompt handed to the agent: where to read, where to write and what to do. */
    static String prompt(String input, String output, String instruction) {
        return """
                Edit the image %s in the current directory according to the instruction below.

                Instruction:
                %s

                Save the edited image as %s in the current directory.

                Rules:
                - Never modify or delete %s; it is the original.
                - Write only %s, no other files.
                - Use the tools you have (shell, Python with Pillow, ImageMagick, ...) to process the pixels.
                - Keep the overall composition unless the instruction asks for a change.
                """.formatted(input, instruction == null ? "" : instruction.trim(), output, input, output);
    }

    /** The full command line which starts OpenCode for one edit. */
    static List<String> command(String executable, String model, String prompt) {
        List<String> command = new ArrayList<>(executable(executable));
        command.add("run");
        // The agent runs unattended, so permissions must not stop at a prompt.
        command.add("--auto");
        // Scripted runs stay out of the session list.
        command.add("--archived");
        if (model != null && !model.isBlank()) {
            command.add("--model");
            command.add(model.trim());
        }
        command.add(prompt);
        return command;
    }

    /** Splits the configured command and makes the executable startable on this platform. */
    private static List<String> executable(String setting) {
        String[] tokens = (setting == null || setting.isBlank() ? "opencode" : setting.trim()).split("\\s+");
        String resolved = resolve(tokens[0]);
        List<String> command = new ArrayList<>();
        if (isWindows() && (resolved.toLowerCase(Locale.ROOT).endsWith(".cmd") || resolved.toLowerCase(Locale.ROOT).endsWith(".bat"))) {
            // CreateProcess cannot start a batch file directly, and `cmd /c <quoted path>` eats
            // the quotes around a path with spaces. `call` parses the quoted path correctly.
            command.add("cmd.exe");
            command.add("/c");
            command.add("call");
        }
        command.add(resolved);
        command.addAll(Arrays.asList(tokens).subList(1, tokens.length));
        return command;
    }

    /** Finds the executable on the PATH, preferring real executables over shell scripts. */
    static String resolve(String name) {
        if (!isWindows() || name.contains("/") || name.contains("\\") || name.contains(".")) {
            return name;
        }
        String path = System.getenv("PATH");
        if (path == null) {
            return name;
        }
        for (String directory : path.split(java.util.regex.Pattern.quote(File.pathSeparator))) {
            if (directory.isBlank()) {
                continue;
            }
            for (String extension : new String[] {".exe", ".cmd", ".bat", ""}) {
                Path candidate = Path.of(directory, name + extension);
                if (Files.isRegularFile(candidate)) {
                    return candidate.toString();
                }
            }
        }
        return name;
    }

    /** Waits for the run, returning false when the timeout expires first. */
    private static boolean await(Process process, int minutes) {
        try {
            return process.waitFor(Math.max(1, minutes), TimeUnit.MINUTES);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** Stops the agent and everything it started. */
    private static void stop(Process process) {
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
    }

    /** Feeds the agent's output to the caller line by line, without terminal colour codes. */
    private static void pump(InputStream stream, Output output) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (output != null) {
                    output.line(line.replaceAll("\u001B\\[[0-9;?]*[A-Za-z]", ""));
                }
            }
        } catch (IOException ignored) {
            // The process ending closes the stream; nothing is left to report.
        }
    }

    /** Removes the scratch directory, best effort. */
    private static void delete(Path root) {
        try (Stream<Path> paths = Files.walk(root)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // A leftover scratch file is harmless.
                }
            });
        } catch (IOException ignored) {
            // A leftover scratch directory is harmless.
        }
    }

    /** The extension of the source, kept so the agent's tools can recognise the format. */
    private static String extension(Photo photo) {
        String extension = photo.extension() == null ? "" : photo.extension().trim().toLowerCase(Locale.ROOT);
        if (extension.isEmpty() || !extension.matches("[a-z0-9]{1,5}")) {
            return ".img";
        }
        return "." + extension;
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
    }
}
