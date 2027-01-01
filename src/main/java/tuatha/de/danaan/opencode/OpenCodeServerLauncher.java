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
        return run(executable, TIMEOUT.toSeconds(), "起動がタイムアウトしました", "service", "start");
    }

    /**
     * Upgrades OpenCode to the target version (or the latest when blank) and restarts the shared
     * service so the new binary is actually used.
     */
    public static Result upgrade(String executable, String target) {
        List<String> arguments = new ArrayList<>();
        arguments.add("upgrade");
        if (target != null && !target.isBlank()) {
            arguments.add(target.strip());
        }
        Result upgraded = run(executable, 120, "アップデートがタイムアウトしました", arguments.toArray(String[]::new));
        if (!upgraded.success()) {
            return upgraded;
        }
        Result restarted = run(executable, TIMEOUT.toSeconds(), "サービス再起動がタイムアウトしました", "service",
                "restart");
        if (!restarted.success()) {
            return restarted;
        }
        String detail = upgraded.detail();
        if (!restarted.detail().isEmpty()) {
            detail = detail.isEmpty() ? restarted.detail() : detail + "\n" + restarted.detail();
        }
        return new Result(true, detail);
    }

    private static Result run(String executable, long timeoutSeconds, String timeoutMessage, String... arguments) {
        Process process = null;
        try {
            ProcessBuilder builder = new ProcessBuilder(command(executable, arguments));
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
            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
                return new Result(false, timeoutMessage);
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
            return new Result(false, "処理が中断されました");
        } catch (IOException e) {
            String message = e.getMessage();
            return new Result(false, message == null || message.isBlank() ? e.getClass().getSimpleName() : message);
        }
    }

    /** The full command line which starts the background service. */
    static List<String> command(String executable) {
        return command(executable, "service", "start");
    }

    /** Builds a command from the configured executable, keeping its fixed arguments first. */
    static List<String> command(String executable, String... arguments) {
        String configured = executable == null || executable.isBlank() ? "opencode" : executable.strip();
        String[] tokens = configured.split("\\s+");
        List<String> command = new ArrayList<>(executable(tokens));
        for (String argument : arguments) {
            command.add(argument);
        }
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
