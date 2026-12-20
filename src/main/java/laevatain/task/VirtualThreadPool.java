/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.task;

import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runs {@link Task}s on virtual threads with a bounded number of concurrent leaf tasks.
 * <p>
 * Groups do not occupy a permit: they only wait for their children, which themselves are submitted
 * to this pool. Blocking I/O and sleeps are cheap on virtual threads, but bodies should avoid
 * {@code synchronized} blocks around blocking calls so the carrier thread is not pinned.
 * </p>
 */
public final class VirtualThreadPool implements AutoCloseable {

    private static final VirtualThreadPool SHARED = new VirtualThreadPool("laevatain-task",
            Math.clamp(Runtime.getRuntime().availableProcessors() * 4, 8, 64));

    private final String name;

    private final ExecutorService executor;

    private final Semaphore permits;

    private final AtomicBoolean closed = new AtomicBoolean();

    private final Set<Task<?>> running = ConcurrentHashMap.newKeySet();

    /** Creates a pool with the given thread name prefix and maximum leaf concurrency. */
    public VirtualThreadPool(String name, int parallelism) {
        this.name = Objects.requireNonNull(name);
        this.permits = new Semaphore(Math.max(1, parallelism));
        this.executor = Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name(name + "-", 0).factory());
    }

    /** @return the pool shared by the application's task sources */
    public static VirtualThreadPool shared() {
        return SHARED;
    }

    /** @return the thread name prefix of this pool */
    public String name() {
        return name;
    }

    /** @return the number of submitted tasks which have not left the pool yet */
    public int activeCount() {
        return running.size();
    }

    /** @return true after {@link #close()} */
    public boolean isClosed() {
        return closed.get();
    }

    /**
     * Submits a task to the pool and registers it for the progress view.
     *
     * @return the same task, so callers can attach listeners or await its result
     */
    public <V> Task<V> submit(Task<V> task) {
        Objects.requireNonNull(task);
        if (closed.get()) {
            throw new IllegalStateException("task pool is closed: " + name);
        }
        TaskRegistry.global().add(task);
        running.add(task);
        executor.execute(() -> execute(task));
        return task;
    }

    /** Requests cancellation of every task currently submitted to this pool. */
    public void cancelAll() {
        running.forEach(Task::cancel);
    }

    /** Cancels outstanding work and releases the pool's threads. */
    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            cancelAll();
            executor.shutdownNow();
        }
    }

    private void execute(Task<?> task) {
        boolean leaf = !(task instanceof TaskGroup);
        boolean acquired = false;
        if (leaf) {
            while (!acquired && !closed.get() && !task.isCancelled()) {
                try {
                    acquired = permits.tryAcquire(50, TimeUnit.MILLISECONDS);
                } catch (InterruptedException interrupted) {
                    task.cancel();
                    Thread.currentThread().interrupt();
                }
            }
            if (!acquired) {
                task.cancel();
                running.remove(task);
                return;
            }
        }
        try {
            if (!closed.get()) {
                task.run();
            }
        } finally {
            if (acquired) {
                permits.release();
            }
            running.remove(task);
        }
    }
}
