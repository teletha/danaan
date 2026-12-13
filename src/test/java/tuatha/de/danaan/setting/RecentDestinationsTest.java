/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.setting;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RecentDestinationsTest {

    @TempDir
    Path temporary;

    @Test
    void rememberPrependsDeduplicatesAndCapsTheList() {
        String previous = RecentDestinations.get().recent.get();
        try {
            RecentDestinations.get().recent.set("");
            Path first = temporary.resolve("first").toAbsolutePath().normalize();
            Path second = temporary.resolve("second").toAbsolutePath().normalize();

            RecentDestinations.remember(first);
            RecentDestinations.remember(second);
            RecentDestinations.remember(first);

            assertEquals(List.of(first, second), RecentDestinations.list());

            for (int index = 0; index < 10; index++) {
                RecentDestinations.remember(temporary.resolve("folder-" + index));
            }
            assertEquals(8, RecentDestinations.list().size());
            assertEquals(temporary.resolve("folder-9").toAbsolutePath().normalize(),
                    RecentDestinations.list().get(0));
        } finally {
            RecentDestinations.get().recent.set(previous);
        }
    }
}
