package dev.universaladmin.scheduler;

import dev.universaladmin.localization.LocaleScope;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.bukkit.plugin.Plugin;

/**
 * Default {@link TaskScheduler}. Background work runs on a virtual-thread
 * executor (stable since Java 21), which suits blocking JDBC calls well:
 * each database call gets its own cheap thread instead of contending for a
 * small fixed pool. Main-thread hops go through Bukkit's own scheduler.
 */
public final class PaperTaskScheduler implements TaskScheduler {

    private final Plugin plugin;
    private final ExecutorService backgroundExecutor = Executors.newVirtualThreadPerTaskExecutor();
    private final Duration closeTimeout;
    /** Work handed in and not finished yet, for {@link #close()}. */
    private final AtomicInteger running = new AtomicInteger();
    /**
     * Runs work in the language scope it was handed in from - the whole run,
     * so what completes the future and reacts to it (an answer to the player)
     * keeps that player's language. See {@link LocaleScope}.
     */
    private final Executor scoped = task -> submit(LocaleScope.wrap(task));

    public PaperTaskScheduler(Plugin plugin) {
        this(plugin, Duration.ofSeconds(10));
    }

    PaperTaskScheduler(Plugin plugin, Duration closeTimeout) {
        this.plugin = plugin;
        this.closeTimeout = closeTimeout;
    }

    private void submit(Runnable task) {
        running.incrementAndGet();
        try {
            backgroundExecutor.execute(() -> {
                try {
                    task.run();
                } finally {
                    finished();
                }
            });
        } catch (RejectedExecutionException e) {
            finished();
            throw e;
        }
    }

    private void finished() {
        if (running.decrementAndGet() == 0) {
            synchronized (running) {
                running.notifyAll();
            }
        }
    }

    @Override
    public <T> CompletableFuture<T> supplyAsync(Supplier<T> task) {
        return CompletableFuture.supplyAsync(task, scoped);
    }

    @Override
    public CompletableFuture<Void> runAsync(Runnable task) {
        return CompletableFuture.runAsync(task, scoped);
    }

    @Override
    public void runOnMainThread(Runnable task) {
        plugin.getServer().getScheduler().runTask(plugin, LocaleScope.wrap(task));
    }

    /**
     * Waits (10 seconds at most) until all background work is done, then
     * stops. New work is accepted while waiting: a change that is saved in
     * two steps hands in the second when the first is finished, and refusing
     * that would save half of it.
     */
    @Override
    public void close() {
        long deadline = System.nanoTime() + closeTimeout.toNanos();
        try {
            synchronized (running) {
                long left;
                while (running.get() > 0 && (left = deadline - System.nanoTime()) > 0) {
                    TimeUnit.NANOSECONDS.timedWait(running, left);
                }
            }
            backgroundExecutor.shutdown();
            if (!backgroundExecutor.awaitTermination(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS)) {
                plugin.getLogger().warning("Some background work was still running on shutdown and was stopped.");
                backgroundExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            backgroundExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
