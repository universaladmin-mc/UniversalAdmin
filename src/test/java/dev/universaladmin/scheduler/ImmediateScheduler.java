package dev.universaladmin.scheduler;

import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** Runs everything right away on the calling thread - like the real one, a "main thread" task that throws is gone without a word. */
public final class ImmediateScheduler implements TaskScheduler {

    @Override
    public <T> CompletableFuture<T> supplyAsync(Supplier<T> task) {
        return CompletableFuture.completedFuture(task.get());
    }

    @Override
    public CompletableFuture<Void> runAsync(Runnable task) {
        task.run();
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public void runOnMainThread(Runnable task) {
        try {
            task.run();
        } catch (RuntimeException swallowed) {
            // Bukkit logs it and goes on.
        }
    }

    @Override
    public void close() {
    }
}
