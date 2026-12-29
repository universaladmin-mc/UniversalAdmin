package dev.universaladmin.scheduler;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.logging.Logger;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

class PaperTaskSchedulerTest {

    private static Plugin plugin() {
        Plugin plugin = mock(Plugin.class);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("test"));
        return plugin;
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    /** What the plugin relies on when it is disabled: everything is saved before the database is closed. */
    @Test
    void closeWaitsForWorkAndForWhatItHandsInNext() {
        PaperTaskScheduler scheduler = new PaperTaskScheduler(plugin());
        List<String> saved = new CopyOnWriteArrayList<>();
        CompletableFuture<Void> all = scheduler.runAsync(() -> {
            sleep(100);
            saved.add("first");
        }).thenCompose(ignored -> scheduler.runAsync(() -> {
            sleep(100);
            saved.add("second");
        }));

        scheduler.close();

        assertEquals(List.of("first", "second"), saved);
        assertTrue(all.isDone());
        assertDoesNotThrow(all::join);
    }

    @Test
    void closeDoesNotWaitForeverForStuckWork() {
        PaperTaskScheduler scheduler = new PaperTaskScheduler(plugin(), Duration.ofMillis(100));
        CountDownLatch interrupted = new CountDownLatch(1);
        scheduler.runAsync(() -> {
            try {
                Thread.sleep(60_000);
            } catch (InterruptedException e) {
                interrupted.countDown();
            }
        });

        long start = System.nanoTime();
        scheduler.close();

        assertTrue(Duration.ofNanos(System.nanoTime() - start).toSeconds() < 10);
        assertDoesNotThrow(() -> assertTrue(interrupted.await(5, java.util.concurrent.TimeUnit.SECONDS)));
    }
}
