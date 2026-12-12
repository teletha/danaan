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

import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * A task which owns a set of child tasks and displays their combined progress as one row.
 * <p>
 * The plan adds children with {@link #submit(Task)}; the group waits for all of them, aggregates
 * their progress and propagates cancellation. Children run on the pool without occupying the
 * group's own worker slot, so a group can safely wait even with a parallelism of one.
 * </p>
 */
public final class TaskGroup extends Task<Void> {

    private final Consumer<TaskGroup> plan;

    private final List<Task<?>> children = new CopyOnWriteArrayList<>();

    private Task<?> previous;

    private VirtualThreadPool pool = VirtualThreadPool.shared();

    private TaskGroup(String title, Consumer<TaskGroup> plan) {
        super(title);
        this.plan = plan;
    }

    /** Creates a group whose plan submits its children. */
    public static TaskGroup of(String title, Consumer<TaskGroup> plan) {
        return new TaskGroup(title, plan);
    }

    /** Creates an empty group; children can be added later with {@link #submit(Task)}. */
    public static TaskGroup of(String title) {
        return of(title, group -> {
        });
    }

    /** @return an immutable snapshot of the children */
    public List<Task<?>> children() {
        return List.copyOf(children);
    }

    /** @return the pool used for children of this group */
    public VirtualThreadPool pool() {
        return pool;
    }

    /** Changes the pool used for children of this group. */
    public TaskGroup pool(VirtualThreadPool value) {
        if (value != null) {
            pool = value;
        }
        return this;
    }

    /** Registers a child without submitting it, useful when the caller manages execution. */
    public <V> Task<V> add(Task<V> child) {
        child.parent(this);
        children.add(child);
        return child;
    }

    /** Registers a child and submits it to the group's pool. */
    public <V> Task<V> submit(Task<V> child) {
        add(child);
        return pool.submit(child);
    }

    /**
     * Adds a phase which starts after the previous phase succeeded. Failed or cancelled phases
     * cancel the phases behind them, so a group never performs later work with stale input.
     */
    public <V> Task<V> then(Task<V> child) {
        Task<?> ancestor = previous;
        add(child);
        previous = child;
        if (ancestor == null) {
            pool.submit(child);
        } else {
            ancestor.onDone(done -> {
                if (child.state() != TaskState.PENDING) {
                    return;
                }
                if (done.state() == TaskState.SUCCEEDED) {
                    pool.submit(child);
                } else {
                    child.cancel();
                }
            });
        }
        return child;
    }

    @Override
    public boolean cancel() {
        boolean changed = super.cancel();
        if (changed) {
            children.forEach(Task::cancel);
        }
        return changed;
    }

    @Override
    protected Void execute(TaskContext context) throws Exception {
        plan.accept(this);
        try {
            await(context);
        } catch (InterruptedException interrupted) {
            children.forEach(Task::cancel);
            if (context.isCancelled()) {
                throw new CancellationException(title());
            }
            Thread.currentThread().interrupt();
            throw interrupted;
        } catch (CancellationException cancelled) {
            children.forEach(Task::cancel);
            throw cancelled;
        }
        return null;
    }

    private void await(TaskContext context) throws Exception {
        while (true) {
            context.checkCancelled();
            long done = 0;
            int finished = 0;
            String status = null;
            String title = null;
            String lastDetail = null;
            for (Task<?> child : children) {
                double fraction = child.state().isTerminal() ? 1 : child.progress().fraction();
                done += Math.round(fraction * 100);
                String text = child.detail().isBlank() ? child.progress().status() : child.detail();
                String item = child.progress().currentItem();
                if (!item.isEmpty()) {
                    text = text.isBlank() ? item : text + "  ·  " + item;
                }
                if (!text.isBlank()) {
                    lastDetail = text;
                }
                if (child.state().isTerminal()) {
                    finished++;
                } else {
                    if (title == null && !child.title().isBlank()) {
                        title = child.title();
                    }
                    if (status == null && !text.isBlank()) {
                        status = text;
                    }
                }
            }
            if (title != null) {
                context.title(title);
            }
            if (status == null) {
                status = lastDetail == null ? finished + " / " + children.size() + " 件完了" : lastDetail;
            }
            context.progress(done, Math.max(1, children.size()) * 100L, status);
            if (finished == children.size()) {
                List<String> failed = children.stream().filter(child -> child.state() == TaskState.FAILED)
                        .map(Task::title).toList();
                if (!failed.isEmpty()) {
                    throw new IllegalStateException("失敗したタスク: " + String.join(", ", failed));
                }
                return;
            }
            Thread.sleep(25);
        }
    }
}
