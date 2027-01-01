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

import java.util.List;

/** One page of session messages ordered oldest to newest, and the cursor for older messages. */
public record SessionPage(List<ChatMessage> messages, String olderCursor) {
}
