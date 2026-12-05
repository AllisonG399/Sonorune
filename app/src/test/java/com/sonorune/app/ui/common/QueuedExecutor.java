package com.sonorune.app.ui.common;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.Executor;

/**
 * An executor for tests that holds submitted tasks until the test runs them. It stands in for a
 * worker thread or the JavaFX Application Thread, so a test can check the state between steps.
 */
public final class QueuedExecutor implements Executor {

    private final Queue<Runnable> tasks = new ArrayDeque<>();

    @Override
    public void execute(Runnable task) {
        tasks.add(task);
    }

    /** Runs every queued task, including tasks queued while running, in order. */
    public void runAll() {
        Runnable task;
        while ((task = tasks.poll()) != null) {
            task.run();
        }
    }

    /** Whether no task is waiting. */
    public boolean isEmpty() {
        return tasks.isEmpty();
    }
}
