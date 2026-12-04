package com.sonorune.app.ui.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.Test;

class BackgroundRunnerTest {

    private final QueuedExecutor worker = new QueuedExecutor();
    private final QueuedExecutor uiThread = new QueuedExecutor();
    private final BackgroundRunner runner = new BackgroundRunner(worker, uiThread);

    private final List<String> calls = new ArrayList<>();

    @Test
    void runsTheWorkOnTheWorkerAndTheResultOnTheUiThread() {
        runner.run(
                "Loading",
                () -> {
                    calls.add("work");
                    return "result";
                },
                result -> calls.add("success: " + result),
                failure -> calls.add("failure"));

        assertThat(calls).isEmpty(); // nothing runs on the calling thread

        worker.runAll();
        assertThat(calls).containsExactly("work"); // the result waits for the UI thread

        uiThread.runAll();
        assertThat(calls).containsExactly("work", "success: result");
    }

    @Test
    void handsAFailureToTheFailureCallbackOnTheUiThread() {
        IOException problem = new IOException("database is locked");

        runner.run(
                "Loading",
                () -> {
                    throw problem;
                },
                result -> calls.add("success"),
                failure -> calls.add("failure: " + failure.getMessage()));
        worker.runAll();
        assertThat(calls).isEmpty();

        uiThread.runAll();
        assertThat(calls).containsExactly("failure: database is locked");
    }

    @Test
    void handsBackResultsInTheOrderTheWorkWasSubmitted() {
        runner.run("First", () -> "first", calls::add, failure -> calls.add("failure"));
        runner.run("Second", () -> "second", calls::add, failure -> calls.add("failure"));

        worker.runAll();
        uiThread.runAll();

        assertThat(calls).containsExactly("first", "second");
    }

    @Test
    void passesOnANullResult() {
        List<Object> results = new ArrayList<>();
        runner.run("Loading", () -> null, results::add, failure -> calls.add("failure"));

        worker.runAll();
        uiThread.runAll();

        assertThat(results).containsExactly((Object) null);
        assertThat(calls).isEmpty();
    }

    @Test
    void rejectsMissingArguments() {
        assertThatThrownBy(() -> new BackgroundRunner(null, uiThread))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new BackgroundRunner(worker, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> runner.run("Loading", null, result -> {}, failure -> {}))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> runner.run("Loading", () -> "x", null, failure -> {}))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> runner.run("Loading", () -> "x", result -> {}, null))
                .isInstanceOf(NullPointerException.class);
        assertThat(worker.isEmpty()).isTrue();
    }

    /** Holds submitted tasks until the test runs them, so each thread's step can be checked. */
    private static final class QueuedExecutor implements Executor {
        private final Queue<Runnable> tasks = new ArrayDeque<>();

        @Override
        public void execute(Runnable task) {
            tasks.add(task);
        }

        void runAll() {
            Runnable task;
            while ((task = tasks.poll()) != null) {
                task.run();
            }
        }

        boolean isEmpty() {
            return tasks.isEmpty();
        }
    }
}
