package dev.universaladmin.modules.backups;

import dev.universaladmin.scheduler.TaskScheduler;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** Background work happens at once; the main thread only moves when a test calls {@link #tick}. */
final class ManualScheduler implements TaskScheduler {

    private final Deque<Runnable> mainThread = new ArrayDeque<>();

    @Override
    public <T> CompletableFuture<T> supplyAsync(Supplier<T> task) {
        try {
            return CompletableFuture.completedFuture(task.get());
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    @Override
    public CompletableFuture<Void> runAsync(Runnable task) {
        return supplyAsync(() -> {
            task.run();
            return null;
        });
    }

    @Override
    public void runOnMainThread(Runnable task) {
        mainThread.add(task);
    }

    /** Runs what is due in this tick - not what it schedules for the next one. */
    void tick() {
        for (int due = mainThread.size(); due > 0; due--) {
            mainThread.poll().run();
        }
    }

    void runAll() {
        while (!mainThread.isEmpty()) {
            tick();
        }
    }

    /** The server is killed: what was to happen next does not. */
    void crash() {
        mainThread.clear();
    }

    @Override
    public void close() {
    }
}
