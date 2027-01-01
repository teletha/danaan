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

/**
 * A failed OpenCode server request. A status of zero means the server could not be reached or the
 * shared background service could not be discovered.
 */
public final class OpenCodeException extends Exception {

    private static final long serialVersionUID = 1L;

    private final int status;

    public OpenCodeException(int status, String message) {
        super(message);
        this.status = status;
    }

    public OpenCodeException(int status, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    /** The HTTP status code, or zero when the server was unreachable. */
    public int status() {
        return status;
    }

    /** Whether the failure is a connection or service discovery problem. */
    public boolean isConnectionFailure() {
        return status == 0;
    }

    /** Whether the service file or password is stale and should be rediscovered. */
    boolean isStaleService() {
        return status == 401 || status == 403;
    }
}
