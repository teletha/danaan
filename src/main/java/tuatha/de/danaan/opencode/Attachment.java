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

/** A file sent with a prompt. The URI is a {@code file:} URL or an inline {@code data:} URL. */
public record Attachment(String name, String uri) {
}
