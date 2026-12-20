/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import kiss.Disposable;
import kiss.Variable;

class ARXTextBindingTest {

    @Test
    void getReturnsNullForAnAbsentSourceAndTheCurrentWordingOtherwise() {
        Variable<String> caption = Variable.of("Initial");
        assertNull(ARXTextBinding.get(null));
        assertEquals("Initial", ARXTextBinding.get(caption));
        caption.set("Updated");
        assertEquals("Updated", ARXTextBinding.get(caption));
    }

    @Test
    void rebindReplacesThePreviousSourceAndStopsFollowingIt() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXTextBinding binding = new ARXTextBinding();
            Variable<String> previous = Variable.of("Old");
            Variable<String> current = Variable.of("New");
            List<String> values = new ArrayList<>();

            binding.bind(previous, values::add);
            assertEquals(List.of("Old"), values);
            binding.bind(current, values::add);
            assertEquals(List.of("Old", "New"), values);

            values.clear();
            previous.set("Ignored");
            assertTrue(values.isEmpty());
            current.set("Changed");
            assertEquals(List.of("Changed"), values);
        });
    }

    @Test
    void bindOrClearUnsubscribesAndDeliversNullWhenThereIsNoNewSource() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXTextBinding binding = new ARXTextBinding();
            Variable<String> source = Variable.of("First");
            List<String> values = new ArrayList<>();
            binding.bindOrClear(source, values::add);

            values.clear();
            binding.bindOrClear(null, values::add);
            assertEquals(Collections.singletonList(null), values);

            values.clear();
            source.set("Late translation");
            assertTrue(values.isEmpty());
        });
    }

    @Test
    void bindingNullDisposesTheSourceWithoutClearingTheDisplayedValue() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXTextBinding binding = new ARXTextBinding();
            Variable<String> source = Variable.of("First");
            List<String> values = new ArrayList<>();
            binding.bind(source, values::add);

            values.clear();
            binding.bind(null, values::add);
            assertTrue(values.isEmpty());
            source.set("Late translation");
            assertTrue(values.isEmpty());
        });
    }

    @Test
    void changeArrivingOffTheEdtIsAppliedOnTheEdt() throws Exception {
        Variable<String> source = Variable.of("Initial");
        AtomicReference<Disposable> subscription = new AtomicReference<>();
        AtomicReference<String> applied = new AtomicReference<>();
        CountDownLatch remoteApplied = new CountDownLatch(1);

        SwingUtilities.invokeAndWait(() -> {
            subscription.set(ARXTextBinding.onChange(source, value -> {
                assertTrue(SwingUtilities.isEventDispatchThread());
                applied.set(value);
                if ("Remote".equals(value)) {
                    remoteApplied.countDown();
                }
            }));
            assertEquals("Initial", applied.get());
        });

        try {
            CompletableFuture.runAsync(() -> source.set("Remote")).join();
            assertTrue(remoteApplied.await(5, TimeUnit.SECONDS), "off-EDT update was not applied");
            assertEquals("Remote", applied.get());
        } finally {
            Disposable current = subscription.get();
            if (current != null) {
                SwingUtilities.invokeAndWait(current::dispose);
            }
        }
    }
}
