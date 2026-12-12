/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.sync;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import org.eclipse.jgit.transport.CredentialItem;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.URIish;

/**
 * Supplies HTTPS credentials to JGit without keeping secrets in Danaan's settings.
 * <p>
 * A GitHub token in the environment wins, because it works without starting another process.
 * Otherwise the credentials Git already stored for the user are read through
 * {@code git credential fill}; neither the process output nor the secret is logged.
 * </p>
 */
final class GitCredentials extends CredentialsProvider {

    /** A username and password pair, kept only for the duration of one synchronization. */
    private record Credential(String username, String password) {
    }

    private final Map<String, Optional<Credential>> cache = new ConcurrentHashMap<>();

    @Override
    public boolean isInteractive() {
        return false;
    }

    @Override
    public boolean supports(CredentialItem... items) {
        for (CredentialItem item : items) {
            if (!(item instanceof CredentialItem.Username) && !(item instanceof CredentialItem.Password)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean get(URIish uri, CredentialItem... items) {
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            return false;
        }
        Credential credential = cache.computeIfAbsent(uri.toString(), key -> Optional.ofNullable(lookup(uri))).orElse(null);
        if (credential == null) {
            return false;
        }
        for (CredentialItem item : items) {
            if (item instanceof CredentialItem.Username username) {
                username.setValue(credential.username());
            } else if (item instanceof CredentialItem.Password password) {
                password.setValue(credential.password().toCharArray());
            } else {
                return false;
            }
        }
        return true;
    }

    private static Credential lookup(URIish uri) {
        String host = uri.getHost();
        if (host == null) {
            return null;
        }
        if (isGitHub(host)) {
            String token = firstNonBlank(System.getenv("GH_TOKEN"), System.getenv("GITHUB_TOKEN"));
            if (token != null) {
                return new Credential("x-access-token", token);
            }
        }
        return fromGitCredentialFill(uri);
    }

    private static boolean isGitHub(String host) {
        return host.equalsIgnoreCase("github.com") || host.equalsIgnoreCase("www.github.com");
    }

    /** Asks the user's configured Git credential helpers, without allowing an interactive prompt. */
    private static Credential fromGitCredentialFill(URIish uri) {
        Process process = null;
        try {
            ProcessBuilder builder = new ProcessBuilder("git", "credential", "fill");
            builder.redirectErrorStream(true);
            builder.environment().put("GIT_TERMINAL_PROMPT", "0");
            builder.environment().put("GCM_INTERACTIVE", "never");
            process = builder.start();

            StringBuilder request = new StringBuilder();
            request.append("protocol=").append(uri.getScheme()).append('\n');
            request.append("host=").append(uri.getHost());
            if (uri.getPort() > 0) {
                request.append(':').append(uri.getPort());
            }
            request.append('\n');
            String path = uri.getPath();
            if (path != null && !path.isEmpty()) {
                while (path.startsWith("/")) {
                    path = path.substring(1);
                }
                request.append("path=").append(path).append('\n');
            }
            request.append('\n');

            try (var input = process.getOutputStream()) {
                input.write(request.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return null;
            }
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            String username = null;
            String password = null;
            for (String line : output.split("\\R")) {
                int separator = line.indexOf('=');
                if (separator < 0) {
                    continue;
                }
                String name = line.substring(0, separator);
                String value = line.substring(separator + 1);
                if (name.equals("username")) {
                    username = value;
                } else if (name.equals("password")) {
                    password = value;
                }
            }
            return username == null || password == null ? null : new Credential(username, password);
        } catch (IOException | RuntimeException error) {
            return null;
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }
}
