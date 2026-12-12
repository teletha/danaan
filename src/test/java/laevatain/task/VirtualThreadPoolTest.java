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

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

class VirtualThreadPoolTest {

    @Test
    void boundsConcurrentLeafTasks() throws Exception {
        try (VirtualThreadPool pool = new VirtualThreadPool("test-parallelism", 2)) {
            AtomicInteger active = new AtomicInteger();
            AtomicInteger peak = new AtomicInteger();
            List<CompletableFuture<Void>> futures = new ArrayList<>();
            for (int index = 0; index < 6; index++) {
                futures.add(pool.submit(Task.run("job", context -> {
                    int running = active.incrementAndGet();
                    peak.accumulateAndGet(running, Math::max);
                    try {
                        Thread.sleep(30);
                    } finally {
                        active.decrementAndGet();
                    }
                })).result());
            }
            CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).get(10, TimeUnit.SECONDS);
            assertTrue(peak.get() <= 2, "peak concurrency was " + peak.get());
            assertTrue(peak.get() >= 1);
        }
    }

    @Test
    void groupRunsItsChildrenAndAggregatesTheirProgress() throws Exception {
        try (VirtualThreadPool pool = new VirtualThreadPool("test-group", 2)) {
            AtomicInteger executed = new AtomicInteger();
            TaskGroup group = TaskGroup.of("group", (Consumer<TaskGroup>) plan -> {
                for (int index = 0; index < 3; index++) {
                    plan.submit(Task.run("child " + index, context -> {
                        executed.incrementAndGet();
                        context.progress(1, 1, "done");
                    }));
                }
            }).pool(pool);

            pool.submit(group).result().get(10, TimeUnit.SECONDS);

            assertEquals(3, executed.get());
            assertEquals(3, group.children().size());
            assertEquals(100, group.progress().percent());
            assertEquals(TaskState.SUCCEEDED, group.state());
        }
    }

    @Test
    void phasesRunInOrderAndCancelStopsTheFollowingPhases() throws Exception {
        try (VirtualThreadPool pool = new VirtualThreadPool("test-phases", 2)) {
            List<String> executed = java.util.Collections.synchronizedList(new ArrayList<>());
            CountDownLatch secondStarted = new CountDownLatch(1);
            TaskGroup group = TaskGroup.of("phases", plan -> {
                plan.then(Task.run("first", context -> executed.add("first")));
                plan.then(Task.run("second", context -> {
                    executed.add("second");
                    secondStarted.countDown();
                    while (!context.isCancelled()) {
                        Thread.sleep(5);
                    }
                    context.checkCancelled();
                }));
                plan.then(Task.run("third", context -> executed.add("third")));
            }).pool(pool);

            pool.submit(group);
            assertTrue(secondStarted.await(5, TimeUnit.SECONDS));
            group.cancel();
            Thread.sleep(100);

            assertEquals(List.of("first", "second"), executed);
            assertEquals(TaskState.CANCELLED, group.state());
            assertTrue(group.children().stream().allMatch(child -> child.state().isTerminal()));
        }
    }

    @Test
    void aGroupAndItsChildCountAsOneActiveTask() throws Exception {
        try (VirtualThreadPool pool = new VirtualThreadPool("test-count", 2)) {
            CountDownLatch childRunning = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            TaskRegistry registry = TaskRegistry.global();
            int before = registry.activeCount();
            TaskGroup group = TaskGroup.of("group", (TaskGroup plan) -> plan.submit(Task.run("child", context -> {
                childRunning.countDown();
                release.await();
            }))).pool(pool);

            pool.submit(group);
            assertTrue(childRunning.await(5, TimeUnit.SECONDS));
            assertEquals(before + 1, registry.activeCount(), "a running group counts as one task");

            release.countDown();
            group.result().get(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void closedPoolRejectsNewTasks() {
        VirtualThreadPool pool = new VirtualThreadPool("test-closed", 1);
        pool.close();
        assertTrue(pool.isClosed());
        try {
            pool.submit(Task.run("rejected", context -> {
            }));
            throw new AssertionError("a closed pool must reject submissions");
        } catch (IllegalStateException expected) {
            assertEquals("task pool is closed: test-closed", expected.getMessage());
        }
    }
}
