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

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import javax.swing.SwingUtilities;

/**
 * A cancellable unit of background work with a title, a progress value and a small lifecycle.
 * <p>
 * A task is created with a {@link Body} and submitted to a {@link VirtualThreadPool}. The body
 * receives a {@link TaskContext} which it uses to publish progress and to check for cancellation.
 * All listener notifications are coalesced and delivered on the event dispatch thread, so views
 * may bind themselves without marshalling.
 * </p>
 * <p>
 * Cancellation is cooperative: {@link #cancel()} sets a flag and interrupts the worker so that
 * blocking calls can wake up, but the body decides where it actually stops. Bodies should call
 * {@link TaskContext#checkCancelled()} between files, posts or repositories.
 * </p>
 *
 * @param <V> the result type
 */
public class Task<V> {

    /** The work performed by a task. */
    @FunctionalInterface
    public interface Body<V> {
        V run(TaskContext context) throws Exception;
    }

    /** The work of a task without a result value. */
    @FunctionalInterface
    public interface VoidBody {
        void run(TaskContext context) throws Exception;
    }

    /** A listener registration which can be released when a view disappears. */
    @FunctionalInterface
    public interface Subscription {
        void dispose();
    }

    private static final AtomicLong SEQUENCE = new AtomicLong();

    private final long sequence = SEQUENCE.incrementAndGet();

    private final String initialTitle;

    private final Body<V> body;

    private final CompletableFuture<V> result = new CompletableFuture<>();

    private final AtomicReference<String> title;

    private final AtomicReference<String> detail = new AtomicReference<>("");

    private final AtomicReference<TaskState> state = new AtomicReference<>(TaskState.PENDING);

    private final AtomicReference<TaskProgress> progress = new AtomicReference<>(TaskProgress.INDETERMINATE);

    private final AtomicReference<Throwable> error = new AtomicReference<>();

    private final AtomicReference<Task<?>> parent = new AtomicReference<>();

    private final AtomicBoolean publishPending = new AtomicBoolean();

    private final AtomicBoolean completionPublished = new AtomicBoolean();

    private final List<Consumer<TaskState>> stateListeners = new CopyOnWriteArrayList<>();

    private final List<Consumer<TaskProgress>> progressListeners = new CopyOnWriteArrayList<>();

    private final List<Consumer<Task<V>>> doneListeners = new CopyOnWriteArrayList<>();

    private volatile Thread worker;

    private volatile long startedAt;

    private volatile long finishedAt;

    /** Creates a task with its work and initial title. */
    public Task(String title, Body<V> body) {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("title is required");
        }
        this.initialTitle = title;
        this.title = new AtomicReference<>(title);
        this.body = body;
    }

    /** Constructor for task composites which supply their own {@link #execute(TaskContext)}. */
    protected Task(String title) {
        this(title, null);
    }

    /** Creates a task from a lambda, the usual way to describe background work. */
    public static <V> Task<V> of(String title, Body<V> body) {
        return new Task<>(title, body);
    }

    /** Creates a task without a result value. */
    public static Task<Void> run(String title, VoidBody body) {
        return new Task<>(title, context -> {
            body.run(context);
            return null;
        });
    }

    /** @return the mutable title of this task */
    public String title() {
        return title.get();
    }

    /** @return the title this task was created with */
    public String initialTitle() {
        return initialTitle;
    }

    /** @return the current status message */
    public String detail() {
        return detail.get();
    }

    /** @return the current state */
    public TaskState state() {
        return state.get();
    }

    /** @return the current progress snapshot */
    public TaskProgress progress() {
        return progress.get();
    }

    /** @return the error which ended this task, or null */
    public Throwable error() {
        return error.get();
    }

    /** @return true when the task is cancelling or has been cancelled */
    public boolean isCancelled() {
        TaskState current = state.get();
        return current == TaskState.CANCELLING || current == TaskState.CANCELLED;
    }

    /** @return true when this task will no longer change state */
    public boolean isDone() {
        return state.get().isTerminal();
    }

    /** @return the group this task belongs to, or null */
    public Task<?> parent() {
        return parent.get();
    }

    /** Assigns the owning group; used by {@link TaskGroup}. */
    public void parent(Task<?> owner) {
        parent.set(owner);
    }

    /** @return the elapsed time, or the total run time once the task has finished */
    public Duration elapsed() {
        long begin = startedAt;
        if (begin == 0) {
            return Duration.ZERO;
        }
        long end = finishedAt == 0 ? System.nanoTime() : finishedAt;
        return Duration.ofNanos(Math.max(0, end - begin));
    }

    /** @return a future completed with the result, exceptionally on failure or cancellation */
    public CompletableFuture<V> result() {
        return result;
    }

    /** @return a monotonically increasing identifier used for display ordering */
    public long sequence() {
        return sequence;
    }

    /** Changes the phase title of this task. */
    public void setTitle(String value) {
        if (value != null && !value.equals(title.getAndSet(value))) {
            publish();
        }
    }

    /** Changes the status message of this task. */
    public void setDetail(String value) {
        String text = value == null ? "" : value;
        if (!text.equals(detail.getAndSet(text))) {
            publish();
        }
    }

    /** Publishes a progress value; a non-positive total marks indeterminate progress. */
    public void setProgress(long done, long total, String message) {
        TaskProgress current = progress.get();
        TaskProgress next = new TaskProgress(done, total, message == null ? current.status() : message, current
                .item(), current.secondary(), current.elapsed(), current.remaining());
        if (!next.equals(current)) {
            progress.set(next);
            if (message != null && !message.isBlank()) {
                detail.set(message);
            }
            publish();
        }
    }

    /** Publishes the entry currently being processed, or clears it when {@code value} is blank. */
    public void setItem(String value) {
        TaskProgress current = progress.get();
        TaskProgress next = current.withItem(value);
        if (!next.equals(current)) {
            progress.set(next);
            publish();
        }
    }

    /** Publishes a trailing figure such as the byte size, or clears it when {@code value} is blank. */
    public void setSecondary(String value) {
        TaskProgress current = progress.get();
        TaskProgress next = current.withSecondary(value);
        if (!next.equals(current)) {
            progress.set(next);
            publish();
        }
    }

    /** Publishes the elapsed-time figure, or clears it when {@code value} is blank. */
    public void setElapsed(String value) {
        TaskProgress current = progress.get();
        TaskProgress next = current.withElapsed(value);
        if (!next.equals(current)) {
            progress.set(next);
            publish();
        }
    }

    /** Publishes the estimated remaining-time figure, or clears it when {@code value} is blank. */
    public void setRemaining(String value) {
        TaskProgress current = progress.get();
        TaskProgress next = current.withRemaining(value);
        if (!next.equals(current)) {
            progress.set(next);
            publish();
        }
    }

    /** @return the entry currently being processed, or an empty string */
    public String item() {
        return progress.get().currentItem();
    }

    /** Subscribes to state changes; the listener is always invoked on the EDT. */
    public Subscription onState(Consumer<TaskState> listener) {
        stateListeners.add(listener);
        if (isDone()) {
            emitLater(listener, state.get());
        }
        return () -> stateListeners.remove(listener);
    }

    /** Subscribes to progress changes; the listener is always invoked on the EDT. */
    public Subscription onProgress(Consumer<TaskProgress> listener) {
        progressListeners.add(listener);
        if (isDone()) {
            emitLater(listener, progress.get());
        }
        return () -> progressListeners.remove(listener);
    }

    /** Subscribes to completion; the listener is invoked exactly once on the EDT. */
    public Subscription onDone(Consumer<Task<V>> listener) {
        doneListeners.add(listener);
        if (isDone() && completionPublished.get()) {
            emitLater(listener, this);
        }
        return () -> doneListeners.remove(listener);
    }

    private static <T> void emitLater(Consumer<T> listener, T value) {
        if (SwingUtilities.isEventDispatchThread()) {
            emit(listener, value);
        } else {
            SwingUtilities.invokeLater(() -> emit(listener, value));
        }
    }

    /**
     * Requests cancellation. A running task stops at its next checkpoint and the worker thread is
     * interrupted so blocking calls can wake up; the result future completes with a
     * {@link CancellationException}.
     *
     * @return true when this call changed the task's state
     */
    public boolean cancel() {
        TaskState previous = state.getAndUpdate(current -> switch (current) {
        case PENDING -> TaskState.CANCELLED;
        case RUNNING -> TaskState.CANCELLING;
        default -> current;
        });
        if (previous == TaskState.PENDING) {
            result.completeExceptionally(new CancellationException(title.get()));
        } else if (previous == TaskState.RUNNING) {
            Thread thread = worker;
            if (thread != null) {
                thread.interrupt();
            }
        } else {
            return false;
        }
        publish();
        return true;
    }

    /** Runs the task. Called by {@link VirtualThreadPool}; calling it twice has no effect. */
    public final void run() {
        if (!state.compareAndSet(TaskState.PENDING, TaskState.RUNNING)) {
            return;
        }
        startedAt = System.nanoTime();
        publish();
        Thread previous = worker;
        worker = Thread.currentThread();
        try {
            context.checkCancelled();
            V value = execute(context);
            finish(TaskState.SUCCEEDED, value, null);
        } catch (CancellationException error) {
            finish(TaskState.CANCELLED, null, null);
        } catch (InterruptedException interrupted) {
            if (isCancelled()) {
                finish(TaskState.CANCELLED, null, null);
            } else {
                Thread.currentThread().interrupt();
                finish(TaskState.FAILED, null, interrupted);
            }
        } catch (Throwable failure) {
            finish(TaskState.FAILED, null, failure);
        } finally {
            worker = previous;
        }
    }

    /** Performs the work. Composites override this method instead of supplying a body. */
    protected V execute(TaskContext context) throws Exception {
        if (body == null) {
            throw new IllegalStateException("task has no body");
        }
        return body.run(context);
    }

    private void finish(TaskState proposed, V value, Throwable failure) {
        finishedAt = System.nanoTime();
        if (failure != null) {
            error.set(failure);
            detail.set(failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage());
        }
        TaskState terminal = state.updateAndGet(current -> proposed == TaskState.SUCCEEDED && current == TaskState.CANCELLING
                ? TaskState.CANCELLED : proposed);
        if (terminal == TaskState.SUCCEEDED) {
            result.complete(value);
        } else if (terminal == TaskState.CANCELLED) {
            result.completeExceptionally(new CancellationException(title.get()));
        } else {
            result.completeExceptionally(failure);
        }
        publish();
    }

    private final TaskContext context = new TaskContext() {
        @Override
        public void progress(long done, long total, String message) {
            setProgress(done, total, message);
        }

        @Override
        public void progress(long done, long total, String message, String item) {
            setItem(item);
            setProgress(done, total, message);
        }

        @Override
        public void item(String value) {
            setItem(value);
        }

        @Override
        public void secondary(String value) {
            setSecondary(value);
        }

        @Override
        public void elapsed(String value) {
            setElapsed(value);
        }

        @Override
        public void remaining(String value) {
            setRemaining(value);
        }

        @Override
        public void message(String message) {
            setDetail(message);
        }

        @Override
        public void title(String value) {
            setTitle(value);
        }

        @Override
        public boolean isCancelled() {
            return Task.this.isCancelled();
        }

        @Override
        public void checkCancelled() {
            if (Thread.currentThread().isInterrupted() && state.compareAndSet(TaskState.RUNNING, TaskState.CANCELLING)) {
                publish();
            }
            if (isCancelled()) {
                throw new CancellationException(title.get());
            }
        }
    };

    private void publish() {
        if (!publishPending.compareAndSet(false, true)) {
            return;
        }
        SwingUtilities.invokeLater(() -> {
            publishPending.set(false);
            TaskState current = state.get();
            for (Consumer<TaskState> listener : stateListeners) {
                emit(listener, current);
            }
            for (Consumer<TaskProgress> listener : progressListeners) {
                emit(listener, progress.get());
            }
            TaskRegistry.global().changed(this);
            if (current.isTerminal() && result.isDone() && completionPublished.compareAndSet(false, true)) {
                for (Consumer<Task<V>> listener : doneListeners) {
                    emit(listener, this);
                }
            }
        });
    }

    private static <T> void emit(Consumer<T> listener, T value) {
        try {
            listener.accept(value);
        } catch (RuntimeException ignored) {
            // A broken view must not break the task or the event dispatch thread.
        }
    }
}
