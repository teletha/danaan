/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License").
 * You may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

class TaskTest {

    @Test
    void publishesProgressAndCompletionOnTheEventDispatchThread() throws Exception {
        AtomicReference<TaskState> lastState = new AtomicReference<>();
        AtomicBoolean onEdt = new AtomicBoolean();
        Task<Integer> task = Task.of("addition", context -> {
            for (int index = 1; index <= 4; index++) {
                context.progress(index, 4, "step " + index);
            }
            return 42;
        });
        task.onState(state -> {
            lastState.set(state);
            onEdt.set(SwingUtilities.isEventDispatchThread());
        });
        CountDownLatch completed = new CountDownLatch(1);
        task.onDone(ignored -> completed.countDown());

        task.run();

        assertEquals(TaskState.SUCCEEDED, task.state());
        assertEquals(42, task.result().join());
        assertEquals(4, task.progress().done());
        assertEquals(100, task.progress().percent());
        assertTrue(completed.await(5, TimeUnit.SECONDS));
        assertSame(TaskState.SUCCEEDED, lastState.get());
        assertTrue(onEdt.get());
    }

    @Test
    void cancellationStopsAtTheNextCheckpoint() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch stopped = new CountDownLatch(1);
        Task<Void> task = Task.run("cancellable", context -> {
            started.countDown();
            try {
                while (true) {
                    context.checkCancelled();
                    Thread.sleep(2);
                }
            } finally {
                stopped.countDown();
            }
        });
        Thread worker = new Thread(task::run, "task-test-cancel");
        worker.setDaemon(true);
        worker.start();
        assertTrue(started.await(5, TimeUnit.SECONDS));

        assertTrue(task.cancel());
        assertFalse(task.cancel());
        assertTrue(stopped.await(5, TimeUnit.SECONDS));
        worker.join(5000);
        assertEquals(TaskState.CANCELLED, task.state());
        assertTrue(task.result().isCompletedExceptionally());
    }

    @Test
    void cancellationAndCompletionAgreeOnTheFinalState() throws Exception {
        for (int attempt = 0; attempt < 200; attempt++) {
            CountDownLatch started = new CountDownLatch(1);
            Task<Void> task = Task.run("quick task", context -> started.countDown());
            Thread worker = Thread.startVirtualThread(task::run);
            assertTrue(started.await(5, TimeUnit.SECONDS));
            boolean cancelled = task.cancel();
            worker.join(5000);

            assertFalse(worker.isAlive());
            assertEquals(cancelled ? TaskState.CANCELLED : TaskState.SUCCEEDED, task.state());
            assertEquals(cancelled, task.result().isCancelled());
            assertTrue(task.result().isDone());
        }
    }

    @Test
    void aFailureIsKeptAsTheTaskError() {
        IllegalStateException failure = new IllegalStateException("broken");
        Task<Void> task = Task.run("failing", context -> {
            throw failure;
        });

        task.run();

        assertEquals(TaskState.FAILED, task.state());
        assertSame(failure, task.error());
        assertTrue(task.result().isCompletedExceptionally());
    }

    @Test
    void finishedTasksExpireWithTheirChildren() throws Exception {
        TaskRegistry registry = new TaskRegistry(Duration.ofMillis(750));
        TaskGroup group = TaskGroup.of("collection");
        Task<?> child = group.add(Task.run("search", context -> {}));
        Task<Void> standalone = Task.run("short", context -> {});
        SwingUtilities.invokeAndWait(() -> {
            registry.add(group);
            registry.add(child);
            registry.add(standalone);
        });
        AtomicBoolean splitGroup = new AtomicBoolean();
        CountDownLatch removed = new CountDownLatch(1);
        Task.Subscription subscription = registry.onChanged(tasks -> {
            if (tasks.contains(group) != tasks.contains(child)) {
                splitGroup.set(true);
            }
            if (!tasks.contains(group) && !tasks.contains(standalone)) {
                removed.countDown();
            }
        });
        try {
            child.run();
            SwingUtilities.invokeAndWait(() -> {
                registry.changed(child);
                registry.clearFinished();
            });
            assertTrue(registry.tasks().contains(child), "a completed child stays under a pending parent");

            // Give the child a different expiration time if it incorrectly gets its own timer.
            Thread.sleep(200);
            standalone.run();
            group.run();
            SwingUtilities.invokeAndWait(() -> {
                registry.changed(standalone);
                registry.changed(group);
                assertTrue(registry.tasks().contains(standalone));
                assertTrue(registry.tasks().contains(group));
            });

            assertTrue(removed.await(5, TimeUnit.SECONDS), "finished tasks did not expire");
            SwingUtilities.invokeAndWait(() -> {});
            assertFalse(registry.tasks().contains(standalone));
            assertFalse(registry.tasks().contains(group));
            assertFalse(registry.tasks().contains(child));
            assertFalse(splitGroup.get(), "the parent and child disappear in the same snapshot");
        } finally {
            subscription.dispose();
            SwingUtilities.invokeAndWait(() -> {
                registry.remove(group);
                registry.remove(standalone);
            });
        }
    }

    @Test
    void keepsTheCurrentItemAndTrailingFigureSeparateFromTheStatusMessage() {
        Task<Void> task = Task.run("copy", context -> {
        });
        task.setProgress(1, 4, "working");
        task.setItem("a.txt");
        task.setSecondary("1.2 MB / 4.0 MB");
        assertEquals("a.txt", task.item());
        assertEquals("1.2 MB / 4.0 MB", task.progress().currentSecondary());
        assertEquals("working", task.progress().status());

        task.setProgress(2, 4, "still working");
        assertEquals("a.txt", task.item(), "a progress update keeps the current item");
        assertEquals("1.2 MB / 4.0 MB", task.progress().currentSecondary(),
                "a progress update keeps the trailing figure");

        task.setItem("");
        task.setSecondary("");
        assertNull(task.progress().item());
        assertNull(task.progress().secondary());
        assertEquals("", task.item());
        assertEquals("", task.progress().currentSecondary());
    }

    @Test
    void progressValuesDescribeDeterminateAndIndeterminateWork() {
        assertEquals(-1, TaskProgress.INDETERMINATE.percent());
        assertTrue(TaskProgress.INDETERMINATE.indeterminate());
        assertEquals(0, TaskProgress.INDETERMINATE.fraction());

        TaskProgress half = new TaskProgress(3, 6, "half");
        assertEquals(50, half.percent());
        assertEquals(0.5, half.fraction());
        assertFalse(half.indeterminate());
        assertEquals("half", half.status());
    }
}
