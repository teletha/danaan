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

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import tuatha.de.danaan.setting.AiEditSettings;

/**
 * Starts the shared OpenCode background service with {@code opencode service start} when no
 * running service is found. The command is taken from the configured OpenCode executable so a
 * custom installation path works for both AI edits and the OpenCode activity.
 */
public final class OpenCodeServerLauncher {

    /** The outcome of one start attempt. */
    public record Result(boolean success, String detail) {
    }

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    private OpenCodeServerLauncher() {
    }

    /** Starts the shared service using the configured OpenCode command. */
    public static Result start() {
        return start(AiEditSettings.get().command.get());
    }

    /** Starts the shared service using an explicitly supplied executable or command line. */
    static Result start(String executable) {
        Process process = null;
        try {
            ProcessBuilder builder = new ProcessBuilder(command(executable));
            builder.redirectErrorStream(true);
            process = builder.start();
            final Process started = process;
            try {
                started.getOutputStream().close();
            } catch (IOException e) {
                // The process may have closed stdin already.
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            Thread reader = Thread.ofVirtual().name("danaan-opencode-start-output").start(() -> {
                try (InputStream input = started.getInputStream()) {
                    input.transferTo(output);
                } catch (IOException e) {
                    // The process ended.
                }
            });
            boolean finished = process.waitFor(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
            if (!finished) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
                return new Result(false, "起動がタイムアウトしました");
            }
            reader.join(2000);
            String text = output.toString(StandardCharsets.UTF_8).strip();
            if (process.exitValue() == 0) {
                return new Result(true, text);
            }
            String detail = text.isEmpty() ? "終了コード " + process.exitValue() : text;
            if (detail.length() > 400) {
                detail = detail.substring(0, 400) + "…";
            }
            return new Result(false, detail);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (process != null) {
                process.destroyForcibly();
            }
            return new Result(false, "起動が中断されました");
        } catch (IOException e) {
            String message = e.getMessage();
            return new Result(false, message == null || message.isBlank() ? e.getClass().getSimpleName() : message);
        }
    }

    /** The full command line which starts the background service. */
    static List<String> command(String executable) {
        String configured = executable == null || executable.isBlank() ? "opencode" : executable.strip();
        String[] tokens = configured.split("\\s+");
        List<String> command = new ArrayList<>(executable(tokens));
        command.add("service");
        command.add("start");
        return command;
    }

    private static List<String> executable(String[] tokens) {
        String resolved = resolve(tokens[0]);
        List<String> command = new ArrayList<>();
        if (isWindows() && (resolved.toLowerCase(Locale.ROOT).endsWith(".cmd")
                || resolved.toLowerCase(Locale.ROOT).endsWith(".bat"))) {
            command.add("cmd.exe");
            command.add("/c");
            command.add("call");
        }
        command.add(resolved);
        for (int i = 1; i < tokens.length; i++) {
            command.add(tokens[i]);
        }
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
                File candidate = new File(directory, name + extension);
                if (candidate.isFile()) {
                    return candidate.getAbsolutePath();
                }
            }
        }
        return name;
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }
}
